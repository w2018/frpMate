// frpmate frpc 移动端封装（C ABI）—— 旧版内核分支（frp < 0.55，如 v0.53.2）—— 多实例版
//
// 与 frpc_mobile.go（新版分支）导出的 C ABI 完全一致（含多实例 id），build.ps1 会按
// 目标版本目录自动挑选：存在 pkg/config/source 的用新版桥，否则用本文件。
//
// 旧版 API 差异：
//   config.LoadClientConfig(path, strict) -> (common, proxies, visitors, isLegacy, err)（已 Complete）
//   client.ServiceOptions{Common, ProxyCfgs, VisitorCfgs, ConfigFilePath}
//   svr.UpdateAllConfigurer(proxies, visitors)   （新版是 UpdateConfigSource）
//   svr.GetProxyStatus(name) -> (*proxy.WorkingStatus, error)
//   log.InitLog(file, level, maxDays, disableColor)（新版是 InitLogger）
//   validation.ValidateAllClientConfig(c, proxies, visitors)
//
// 说明：旧版内核没有 xlog 上下文日志，多实例日志会合并到同一个 frpc.log（不区分前缀）。
package main

/*
#include <stdlib.h>
*/
import "C"

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"os"
	"path/filepath"
	"sync"
	"time"
	"unsafe"

	"github.com/fatedier/frp/client"
	frpconfig "github.com/fatedier/frp/pkg/config"
	v1 "github.com/fatedier/frp/pkg/config/v1"
	"github.com/fatedier/frp/pkg/config/v1/validation"
	"github.com/fatedier/frp/pkg/util/log"
	"github.com/fatedier/frp/pkg/util/version"
)

// ------------------------- 状态 -------------------------

type proxyState struct {
	Name       string `json:"name"`
	Type       string `json:"type"`
	Status     string `json:"status"`
	Err        string `json:"err,omitempty"`
	RemoteAddr string `json:"remoteAddr,omitempty"`
}

type statusPayload struct {
	ID        string       `json:"id"`
	Name      string       `json:"name"`
	State     string       `json:"state"`
	Version   string       `json:"version"`
	UptimeSec int64        `json:"uptimeSec"`
	Error     string       `json:"error,omitempty"`
	Proxies   []proxyState `json:"proxies"`
}

type proxyID struct {
	Name string
	Type string
}

type runtimeState struct {
	mu       sync.Mutex
	id       string
	name     string
	state    string
	lastErr  string
	started  time.Time
	svr      *client.Service
	cancel   context.CancelFunc
	runDone  chan struct{}
	proxyIDs []proxyID
	gen      int
}

func (r *runtimeState) setState(s, errMsg string) {
	r.state = s
	r.lastErr = errMsg
}

var (
	instMu    sync.Mutex
	instances = map[string]*runtimeState{}
	logOnce   sync.Once
)

func getInst(id string) *runtimeState {
	instMu.Lock()
	defer instMu.Unlock()
	r, ok := instances[id]
	if !ok {
		r = &runtimeState{id: id, state: "stopped"}
		instances[id] = r
	}
	return r
}

var (
	jsonMu  sync.Mutex
	jsonBuf = &bytes.Buffer{}
)

func toJSON(v any) *C.char {
	jsonMu.Lock()
	defer jsonMu.Unlock()
	jsonBuf.Reset()
	if jsonBuf.Cap() < 8192 {
		jsonBuf.Grow(8192)
	}
	enc := json.NewEncoder(jsonBuf)
	enc.SetEscapeHTML(false)
	if err := enc.Encode(v); err != nil {
		return C.CString(`{"ok":false,"error":"marshal failed"}`)
	}
	b := jsonBuf.Bytes()
	if n := len(b); n > 0 && b[n-1] == '\n' {
		b = b[:n-1]
	}
	return C.CString(string(b))
}

// ------------------------- 配置装载 -------------------------

type loadedConfig struct {
	common   *v1.ClientCommonConfig
	proxies  []v1.ProxyConfigurer
	visitors []v1.VisitorConfigurer
	isLegacy bool
}

func loadConfig(cfgPath string) (*loadedConfig, error) {
	common, proxies, visitors, isLegacy, err := frpconfig.LoadClientConfig(cfgPath, false)
	if err != nil {
		return nil, fmt.Errorf("配置解析失败: %w", err)
	}
	if common == nil {
		return nil, fmt.Errorf("配置解析失败: 缺少 common 段")
	}
	if _, err := validation.ValidateAllClientConfig(common, proxies, visitors); err != nil {
		return nil, fmt.Errorf("配置校验失败: %w", err)
	}
	return &loadedConfig{common: common, proxies: proxies, visitors: visitors, isLegacy: isLegacy}, nil
}

// ------------------------- 导出函数 -------------------------

//export FrpcStart
func FrpcStart(id *C.char, name *C.char, cfgPath *C.char, logDir *C.char) *C.char {
	iid := C.GoString(id)
	if iid == "" {
		return toJSON(map[string]any{"ok": false, "error": "实例 id 为空"})
	}
	instName := C.GoString(name)
	cfg := C.GoString(cfgPath)
	logs := C.GoString(logDir)

	rt := getInst(iid)
	rt.mu.Lock()
	defer rt.mu.Unlock()

	if rt.state == "running" || rt.state == "starting" {
		return toJSON(map[string]any{"ok": false, "error": "该实例已在运行"})
	}
	if cfg == "" {
		rt.setState("error", "配置路径为空")
		return toJSON(map[string]any{"ok": false, "error": "配置路径为空"})
	}
	if logs == "" {
		logs = filepath.Dir(cfg)
	}

	lc, err := loadConfig(cfg)
	if err != nil {
		rt.setState("error", err.Error())
		return toJSON(map[string]any{"ok": false, "error": err.Error()})
	}

	level := "info"
	if lc.common.Log.Level != "" {
		level = lc.common.Log.Level
	}
	logOnce.Do(func() {
		_ = os.MkdirAll(logs, 0o755)
		log.InitLog(filepath.Join(logs, "frpc.log"), level, int64(lc.common.Log.MaxDays), true)
	})

	svr, err := client.NewService(client.ServiceOptions{
		Common:         lc.common,
		ProxyCfgs:      lc.proxies,
		VisitorCfgs:    lc.visitors,
		ConfigFilePath: cfg,
	})
	if err != nil {
		rt.setState("error", err.Error())
		return toJSON(map[string]any{"ok": false, "error": err.Error()})
	}

	ctx, cancel := context.WithCancel(context.Background())
	rt.name = instName
	rt.svr = svr
	rt.cancel = cancel
	rt.gen++
	gen := rt.gen
	rt.setState("starting", "")
	rt.started = time.Now()

	rt.proxyIDs = rt.proxyIDs[:0]
	for _, p := range lc.proxies {
		base := p.GetBaseConfig()
		rt.proxyIDs = append(rt.proxyIDs, proxyID{Name: base.Name, Type: string(base.Type)})
	}

	rd := make(chan struct{})
	rt.runDone = rd

	go func() {
		defer close(rd)
		runErr := svr.Run(ctx)
		rt.mu.Lock()
		defer rt.mu.Unlock()
		if rt.gen != gen {
			return
		}
		if rt.state == "stopped" {
			return
		}
		if runErr != nil {
			rt.setState("error", runErr.Error())
		} else {
			rt.setState("stopped", "")
		}
	}()

	go func() {
		time.Sleep(700 * time.Millisecond)
		rt.mu.Lock()
		defer rt.mu.Unlock()
		if rt.gen == gen && rt.state == "starting" {
			rt.setState("running", "")
		}
	}()

	return toJSON(map[string]any{"ok": true, "version": version.Full(), "legacy": lc.isLegacy, "id": iid})
}

//export FrpcStop
func FrpcStop(id *C.char) *C.char {
	iid := C.GoString(id)
	rt := getInst(iid)
	rt.mu.Lock()
	svr := rt.svr
	cancel := rt.cancel
	rd := rt.runDone
	rt.svr = nil
	rt.cancel = nil
	rt.runDone = nil
	rt.gen++
	rt.setState("stopped", "")
	rt.mu.Unlock()
	stopService(svr, cancel, rd)
	return toJSON(map[string]any{"ok": true, "id": iid})
}

//export FrpcStopAll
func FrpcStopAll() *C.char {
	instMu.Lock()
	ids := make([]string, 0, len(instances))
	for id := range instances {
		ids = append(ids, id)
	}
	instMu.Unlock()
	for _, id := range ids {
		rt := getInst(id)
		rt.mu.Lock()
		svr := rt.svr
		cancel := rt.cancel
		rd := rt.runDone
		rt.svr = nil
		rt.cancel = nil
		rt.runDone = nil
		rt.gen++
		rt.setState("stopped", "")
		rt.mu.Unlock()
		stopService(svr, cancel, rd)
	}
	return toJSON(map[string]any{"ok": true})
}

// stopService 只取消 ctx 并等待 svr.Run 自行退出，避免对同一 Service 并发 Close/GracefulClose
// 造成内部 channel 重复关闭（在 Android 上会表现为 Go runtime 堆损坏、SIGABRT 闪退）。
func stopService(svr *client.Service, cancel context.CancelFunc, rd chan struct{}) {
	if cancel != nil {
		cancel()
	}
	if rd != nil {
		select {
		case <-rd:
		case <-time.After(3 * time.Second):
			if svr != nil {
				svr.Close()
			}
		}
		return
	}
	if svr == nil {
		return
	}
	svr.Close()
}

//export FrpcStatus
func FrpcStatus(id *C.char) *C.char {
	iid := C.GoString(id)
	rt := getInst(iid)
	rt.mu.Lock()
	payload := statusPayload{
		ID:      iid,
		Name:    rt.name,
		State:   rt.state,
		Version: version.Full(),
		Error:   rt.lastErr,
		Proxies: []proxyState{},
	}
	if !rt.started.IsZero() && (rt.state == "running" || rt.state == "starting") {
		payload.UptimeSec = int64(time.Since(rt.started).Seconds())
	}
	svr := rt.svr
	ids := make([]proxyID, len(rt.proxyIDs))
	copy(ids, rt.proxyIDs)
	rt.mu.Unlock()

	if svr != nil {
		for _, id := range ids {
			st := proxyState{Name: id.Name, Type: id.Type, Status: "unknown"}
			if ws, err := svr.GetProxyStatus(id.Name); err == nil && ws != nil {
				st.Status = ws.Phase
				st.Err = ws.Err
				st.RemoteAddr = ws.RemoteAddr
			}
			payload.Proxies = append(payload.Proxies, st)
		}
	}
	return toJSON(payload)
}

//export FrpcReload
func FrpcReload(id *C.char, cfgPath *C.char) *C.char {
	iid := C.GoString(id)
	cfg := C.GoString(cfgPath)
	rt := getInst(iid)
	rt.mu.Lock()
	svr := rt.svr
	rt.mu.Unlock()

	if svr == nil {
		return toJSON(map[string]any{"ok": false, "error": "该实例未运行，无法热重载"})
	}

	lc, err := loadConfig(cfg)
	if err != nil {
		return toJSON(map[string]any{"ok": false, "error": err.Error()})
	}
	if err := svr.UpdateAllConfigurer(lc.proxies, lc.visitors); err != nil {
		return toJSON(map[string]any{"ok": false, "error": err.Error()})
	}
	return toJSON(map[string]any{"ok": true, "id": iid})
}

//export FrpcValidate
func FrpcValidate(cfgPath *C.char) *C.char {
	p := C.GoString(cfgPath)
	if _, err := loadConfig(p); err != nil {
		return toJSON(map[string]any{"ok": false, "error": err.Error()})
	}
	return toJSON(map[string]any{"ok": true, "version": version.Full()})
}


//export FrpcParse
func FrpcParse(cfgPath *C.char) *C.char {
	p := C.GoString(cfgPath)
	lc, err := loadConfig(p)
	if err != nil {
		return toJSON(map[string]any{"ok": false, "error": err.Error()})
	}
	proxyList := make([]any, 0, len(lc.proxies))
	for _, pc := range lc.proxies {
		proxyList = append(proxyList, pc)
	}
	visitorList := make([]any, 0, len(lc.visitors))
	for _, vc := range lc.visitors {
		visitorList = append(visitorList, vc)
	}
	return toJSON(map[string]any{
		"ok":       true,
		"version":  version.Full(),
		"common":   lc.common,
		"proxies":  proxyList,
		"visitors": visitorList,
	})
}

//export FrpcVersion
func FrpcVersion() *C.char {
	return C.CString(version.Full())
}

//export FrpcFree
func FrpcFree(p *C.char) {
	C.free(unsafe.Pointer(p))
}

func main() {}
