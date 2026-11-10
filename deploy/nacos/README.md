# Nacos 配置中心

校园后端通过 Spring Cloud Alibaba Nacos Config 读取配置。单机实例以 `microservice` 模式运行，校园后端只接入配置管理。服务端使用 Java 17，JVM 堆为 256–384 MiB，systemd 内存上限为 768 MiB。部署单元见 [doupi-nacos.service](doupi-nacos.service)。

2026-11-10 已部署并接通正式 `doupi-server`。隔离测试验证了授权读取、Nacos 不可达且无快照时的回退启动，之后恢复测试后端原版本。正式后端已读取配置，HTTPS 公开查询通过，匿名会话查询返回 `401`。Nacos 拒绝匿名读取，原生 API、gRPC 和控制台端口仅限服务器本机访问。

## 控制台改配置

1. 打开 [doupi.cloud/nacos](https://doupi.cloud/nacos)，浏览器会跳转至 [nacos.doupi.cloud](https://nacos.doupi.cloud/next/)，直接显示 Nacos 登录页。独立子域名将控制台的登录状态与校园站点隔开。配置见 [控制台站点](nginx-console.conf) 和 [校园入口跳转](nginx-entry.conf)。Nginx 只代理控制台，拒绝转发 Nacos Server 的 Admin API 和 Client API。

   SSH 隧道也可访问控制台。将本机 `18848` 转发到服务器 `127.0.0.1:18848`，然后打开 `http://127.0.0.1:18848/`。

   ```bash
   ssh -N -L 18848:127.0.0.1:18848 <已有SSH目标>
   ```

2. 进入 Nacos 登录页后使用管理员账号 `nacos`。管理员凭据保存在服务器 `/etc/doupi/nacos-admin.env`，只有 root 可读。后端使用独立只读账号。
3. 打开命名空间 `doupi`，选中分组 `DOUPI_SERVER` 下的 `doupi-runtime.yaml`，按需填写并发布。以下值是格式示例。保留 YAML 引号，特别是纯数字的短信 ID。

   ```yaml
   plan:
     wechat:
       app-id: '学校小程序AppID'
       secret: '同一小程序的AppSecret'
       trusted-proxies: '127.0.0.1'
     sms:
       secret-id: '腾讯云API凭据ID'
       secret-key: '腾讯云API凭据密钥'
       sdk-app-id: '原短信应用SdkAppId'
       sign-name: '原已审核短信签名内容'
       login-template-id: '原登录模板ID'
       region: 'ap-guangzhou'
   ```

4. 在服务器执行 `sudo systemctl restart doupi-server`。当前在启动时加载配置。微信与短信客户端会在重启后重新读取，应用无需重新打包。环境文件中的原变量仍可用于本地和故障回退。
5. 按 [MINI-02 验收清单](../../development-plan/01-miniapp/MINI-02-微信登录与员工绑定.md#本地验证与上线补测) 继续。Nacos 配置发布和数据库迁移分别执行。

## 运行位置

| 项目 | 位置 |
|---|---|
| Nacos HTTP、客户端 gRPC | `127.0.0.1:8848`、`127.0.0.1:9848` |
| 私有控制台 | `127.0.0.1:18848` |
| HTTPS 网关 | `nacos.doupi.cloud`，站点配置为 `/etc/nginx/conf.d/doupi-nacos-subdomain.conf` |
| 校园入口跳转 | `doupi.cloud/nacos` 和 `doupi.cloud/nacos/`，由校园 HTTPS 站点加载 `/etc/nginx/snippets/doupi-nacos-entry.conf` |
| 子域名证书 | `/etc/letsencrypt/live/nacos.doupi.cloud/`，`certbot.timer` 检查续期 |
| 原 HTTPS 网关 | `doupi.cloud:8443`，配置为 `/etc/nginx/conf.d/doupi-nacos-console.conf` |
| Nacos 版本和数据 | Nacos 3.3.0，`/opt/doupi-nacos/nacos/data` |
| Nacos 服务端配置 | `/opt/doupi-nacos/nacos/conf/application.properties`，部署参数保存在 `/etc/doupi-nacos/nacos-server.properties` |
| 后端 systemd 配置 | `doupi-server.service.d/90-nacos-config.conf`、`/etc/doupi/nacos-client.env` |
| 后端配置快照 | `/var/lib/doupi-nacos-client`，仅服务账户和 root 可读 |

Nacos 实例使用本地持久化存储。普通 YAML、历史版本和客户端快照都应按敏感数据管理。备份数据目录时限制读取权限。凭据轮换后旧值可能仍存在于历史或备份中，应按凭据生命周期清理。

从公网验证 `doupi.cloud/nacos` 跳转至 `nacos.doupi.cloud/next/`，HTTPS 证书校验通过，登录页返回 `200`。服务器侧验证原生管理员登录和授权查询，匿名读取命名空间返回 `403`。Certbot 使用 `/var/www/nacos-acme` 完成 HTTP-01 校验，续期后检查并重载 Nginx。

恢复域名入口的网关密码验证时，使用 `/var/backups/doupi-nacos-single-login.6pJYrwpc/doupi-nacos-subdomain.conf` 恢复站点文件，执行 `sudo nginx -t` 后重载 Nginx。若要撤销整个域名入口，从校园 HTTPS 站点撤下跳转片段的引用，停用子域名站点配置。域名入口初次启用前的备份在 `/var/backups/doupi-nacos-entry.ZnKnVDRd`。

原 `8443` 网关使用 `nacos-console` 及 `/etc/doupi/nacos-gateway.env` 中的密码作为第一层。其控制台脚本过滤依赖域名站点文件顶部定义的 `$doupi_nacos_dollar` 变量。

## 需要你手动完成

- 学校管理员在 Nacos 填写 `plan.wechat.secret`。小程序 AppID 已预填。测试短信时再填写 `plan.sms` 下的五项凭据与模板参数。发布后由运维重启 `doupi-server`，待真机验证两种登录。
- 数据库管理员按 [MINI-02 迁移与验收清单](../../development-plan/01-miniapp/MINI-02-微信登录与员工绑定.md#本地验证与上线补测) 执行原增量 SQL，再配置后台核实角色。正式库只读检查时，迁移表、账号版本字段和核实权限均未发现。Nacos 自身使用内置存储，无需执行 SQL。
- 后端本次从本地已验证的制品发布。下一次用 GitHub 发布工作流前，把当前 Nacos 接入代码纳入发布分支，以便工作流构建同样支持 Nacos 的版本。

## 验证和恢复

- 在服务器检查 `sudo systemctl is-active doupi-nacos` 和 `curl -fsS http://127.0.0.1:8848/nacos/v3/admin/core/state/readiness`。现有 API 的匿名会话查询应继续返回 `401`。
- `SPRING_CONFIG_IMPORT` 使用 `optional:nacos:`。Nacos 暂时不可用时，后端可继续按客户端快照或本地配置启动。依赖某项未配置凭据的接口会继续返回对应的配置错误。
- 本次发布前的 JAR 备份位于 `/data/doupi/backups/doupi-admin-pre-nacos-20261110_155709.jar`。回退时恢复旧 JAR，撤销本次 `90-nacos-config.conf`，执行 `sudo systemctl daemon-reload` 后重启。Nacos 的数据独立于学校业务数据库。
