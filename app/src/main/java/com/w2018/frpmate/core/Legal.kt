package com.w2018.frpmate.core

/**
 * 关于页与首次启动同意弹窗用的合规文本。
 * 所有内容均为静态字符串，便于后续做多语言。
 */
object Legal {

    const val APP_NAME = "FrpMate"

    const val AUTHOR = "w2018"
    const val AUTHOR_HOME = "https://github.com/w2018"

    /** 本项目仓库 */
    const val PROJECT_URL = "https://github.com/w2018/frpMate"
    const val RELEASES_URL = "https://github.com/w2018/frpMate/releases"
    const val ISSUES_URL = "https://github.com/w2018/frpMate/issues"

    /** 上游 frp 项目 */
    const val UPSTREAM_NAME = "fatedier/frp"
    const val UPSTREAM_URL = "https://github.com/fatedier/frp"

    /** 许可证 */
    const val LICENSE_NAME = "Apache License 2.0"
    const val LICENSE_URL = "https://www.apache.org/licenses/LICENSE-2.0"

    /** 隐私政策（本地全文，无外链，避免用户设备上无法打开） */
    val PRIVACY = """
        隐私政策（v1.0）

        一、我们收集什么
        1. 本应用不收集、不上传任何个人身份信息。
        2. 你的服务器配置、代理配置、WebDAV 账号与应用密码，全部仅保存在本机应用私有目录（SharedPreferences / files 目录），不会发送给作者或第三方。
        3. 网络请求仅发生在你主动使用相关功能时：
           - 连接你自己的 frps 服务器（由你填写的地址决定）；
           - WebDAV 备份与恢复（仅发往你填写的 WebDAV 地址）；
           - 检查更新（访问 GitHub Releases API，仅携带应用版本号作为 User-Agent）。

        二、权限说明
        - 网络与网络状态：连接 frps、检查网络类型（仅 Wi-Fi 备份）。
        - 通知：显示前台服务运行状态（Android 8+ 必需）。
        - 开机自启：按你的设置，在设备重启后恢复连接。
        - 电池优化白名单：按你的设置，避免后台被系统强杀。

        三、数据保存与删除
        - 所有数据保存在本机，卸载应用即全部删除。
        - 备份文件保存在应用私有目录，可随时在「备份与恢复」中删除。
        - 本应用没有账号系统，不需要注册、不记录日志到云端。

        四、第三方
        - frp 内核（Apache-2.0）随应用一起打包，由你在本地运行。
        - WebDAV 服务由你自行选择（默认预填坚果云地址，但不代为传输任何凭据）。
    """.trimIndent()

    /** 免责声明 */
    val DISCLAIMER = """
        免责声明

        1. 本应用是 frp（fatedier/frp）的第三方客户端，与 frp 官方及坚果云均无隶属关系。
        2. 使用本应用需要你自己准备并合法拥有 frps 服务端；请勿用于任何违反所在地法律法规的用途。
        3. 因网络环境、服务端配置、系统权限限制导致的连接失败、数据丢失或第三方追责，作者不承担赔偿责任。
        4. 公网暴露内网服务存在安全风险，请自行评估并在服务端启用鉴权、TLS 与访问控制。
        5. 继续使用即表示你已阅读并同意本免责声明与隐私政策。
    """.trimIndent()

    /** 首次启动弹窗正文（隐私政策摘要 + 免责声明摘要） */
    val CONSENT_SUMMARY = """
        使用前请阅读并同意：

        · 本应用不收集个人信息，配置与密码只保存在本机；
        · 网络请求仅用于连接你指定的 frps、WebDAV 备份与检查更新；
        · 本应用是 frp 的第三方客户端，请在合法范围内使用，公网暴露服务的风险由你自行承担。

        完整内容见「设置 → 关于 → 隐私政策 / 免责声明」。
    """.trimIndent()

    const val COPYRIGHT = "Copyright © 2026 w2018"
}