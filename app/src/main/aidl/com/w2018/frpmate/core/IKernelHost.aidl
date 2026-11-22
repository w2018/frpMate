package com.w2018.frpmate.core;

/**
 * 第二个 frp 内核的宿主进程接口（进程 :kernel_alt）。
 *
 * 一个 Android 进程里只能加载一个 Go 运行时，所以另一种内核必须跑在独立进程里；
 * 主进程通过这些方法调用它，从而做到「两个版本的内核同时运行」。
 * 所有返回值都是内核原始 JSON 字符串，主进程侧不再二次包装。
 */
interface IKernelHost {
    /** 宿主进程当前承载的内核 id（如 v0.53.2）。 */
    String kernelTag();

    String start(String id, String name, String configPath, String logDir);
    String stop(String id);
    String stopAll();
    String status(String id);
    String reload(String id, String configPath);
    String validate(String configPath);
    String parse(String configPath);
    String version();
}