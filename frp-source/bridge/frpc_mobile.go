// frpmate frpc 移动端封装（C ABI，供 JNI 桥调用）—— 多实例版
//
// 该文件是「与 frp 版本无关」的桥接层：build.ps1 会把它复制到
// <frp版本目录>/cmd/frpc-mobile/main.go 后再用该版本自带的 go.mod 编译，
// 因此换 frp 版本时无需改这里。
//
// 多实例：一个进程内可同时运行多个 frpc 实例，每个实例用唯一 id 标识，
// 各自连接不同的服务器。日志统一写到 logDir/frpc.log，并由 xlog 给每行
// 加上 [实例名] 前缀，App 侧据此按服务器筛选日志。
//
// 导出函数（C ABI，见生成的 libfrpc_core.h）：
//   FrpcStart(id, name, configPath, logDir) -> JSON
//   FrpcStop(id)                            -> JSON
//   FrpcStopAll()                           -> JSON
//   FrpcStatus(id)                          -> JSON
//   FrpcReload(id, configPath)              -> JSON
//   FrpcValidate(configPath)                -> JSON
//   FrpcVersion()                           -> char*（静态字符串）
//   FrpcFree(ptr)                           -> 释放上面返回的字符串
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
	"github.com/fatedier/frp/pkg/config/source"
	v1 "github.com/fatedier/frp/pkg/config/v1"
	"github.com/fatedier/frp/pkg/config/v1/validation"
	"github.com/fatedier/frp/pkg/policy/security"
	"github.com/fatedier/frp/pkg/util/log"
	"github.com/fatedier/frp/pkg/util/version"
	"github.com/fatedier/frp/pkg/util/xlog"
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
	state    string // stopped | starting | running | error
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

// 全局实例表
var (
	instMu    sync.Mutex
	instances = map[string]*runtimeState{}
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

// 日志初始化只做一次：所有实例写同一个文件，靠 xlog 前缀区分。
var (
	logOnce    sync.Once
	logInitErr error
)

func ensureLogger(logDir string, level string) error {
	logOnce.Do(func() {
		if logDir == "" {
			logInitErr = fmt.Errorf("日志目录为空")
			return
		}
		if err := os.MkdirAll(logDir, 0o755); err != nil {
			logInitErr = fmt.Errorf("创建日志目录失败: %w", err)
			return
		}
		if level == "" {
			level = "info"
		}
		log.InitLogger(filepath.Join(logDir, "frpc.log"), level, 7, true)
	})
	return logInitErr
}

// toJSON 把任意结构序列化为 C 字符串（由调用方 FrpcFree 释放）。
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
	agg      *source.Aggregator
}

func loadConfig(cfgPath string) (*loadedConfig, error) {
	result, err := frpconfig.LoadClientConfigResult(cfgPath, false)
	if err != nil {
		return nil, fmt.Errorf("配置解析失败: %w", err)
	}

	configSource := source.NewConfigSource()
	if err := configSource.ReplaceAll(result.Proxies, result.Visitors); err != nil {
		return nil, fmt.Errorf("配置装载失败: %w", err)
	}

	aggregator := source.NewAggregator(configSource)
	proxyCfgs, visitorCfgs, err := aggregator.Load()
	if err != nil {
		return nil, fmt.Errorf("配置合并失败: %w", err)
	}

	proxyCfgs, visitorCfgs = frpconfig.FilterClientConfigurers(result.Common, proxyCfgs, visitorCfgs)
	proxyCfgs = frpconfig.CompleteProxyConfigurers(proxyCfgs)
	visitorCfgs = frpconfig.CompleteVisitorConfigurers(visitorCfgs)

	unsafeFeatures := security.NewUnsafeFeatures(nil)
	if _, err := validation.ValidateAllClientConfig(result.Common, proxyCfgs, visitorCfgs, unsafeFeatures); err != nil {
		return nil, fmt.Errorf("配置校验失败: %w", err)
	}

	return &loadedConfig{
		common:   result.Common,
		proxies:  proxyCfgs,
		visitors: visitorCfgs,
		agg:      aggregator,
	}, nil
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
	if lc.common != nil && lc.common.Log.Level != "" {
		level = lc.common.Log.Level
	}
	if err := ensureLogger(logs, level); err != nil {
		rt.setState("error", err.Error())
		return toJSON(map[string]any{"ok": false, "error": err.Error()})
	}

	svr, err := client.NewService(client.ServiceOptions{
		Common:                 lc.common,
		ConfigSourceAggregator: lc.agg,
		UnsafeFeatures:         security.NewUnsafeFeatures(nil),
		ConfigFilePath:         cfg,
	})
	if err != nil {
		rt.setState("error", err.Error())
		return toJSON(map[string]any{"ok": false, "error": err.Error()})
	}

	ctx, cancel := context.WithCancel(context.Background())
	// 给该实例的 ctx 挂上带前缀的 xlog：日志行会带 [实例名]，App 据此按服务器筛选
	xl := xlog.New()
	if instName != "" {
		xl = xl.AppendPrefix(instName)
	}
	ctx = xlog.NewContext(ctx, xl)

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

	return toJSON(map[string]any{"ok": true, "version": version.Full(), "id": iid})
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
		exp := svr.StatusExporter()
		for _, id := range ids {
			st := proxyState{Name: id.Name, Type: id.Type, Status: "unknown"}
			if ws, ok := exp.GetProxyStatus(id.Name); ok && ws != nil {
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
	if err := svr.UpdateConfigSource(lc.common, lc.proxies, lc.visitors); err != nil {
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

func main() {} // c-shared 模式下不会被调用，保留以满足 package main
