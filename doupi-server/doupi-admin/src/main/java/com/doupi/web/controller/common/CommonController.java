package com.doupi.web.controller.common;

import java.util.ArrayList;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.apache.commons.io.FilenameUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.doupi.common.config.DoupiConfig;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.utils.StringUtils;
import com.doupi.common.utils.file.FileUploadUtils;
import com.doupi.common.utils.file.FileUtils;
import com.doupi.framework.config.ServerConfig;

/**
 * 通用文件传输与资源下载控制器
 *
 * <p><b>所属模块：</b>{@code doupi-admin}（后端 Web 接口入口模块）</p>
 * <p><b>所属分层：</b>Controller（HTTP 请求控制层，统一映射路径前缀 {@code /common}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b></p>
 * <ul>
 *   <li>提供通用临时文件下载（{@code GET /common/download}），主要承接导出生成的临时文件下载及可选的下载后清理；</li>
 *   <li>提供基于内容哈希的 0 流量秒传预检（{@code GET /common/check-hash}），在客户端传输文件体之前先探测服务端是否已存在同内容文件；</li>
 *   <li>提供通用单文件上传（{@code POST /common/upload}），支持携带 {@code fileHash} 触发跨天永久去重秒传与落盘；</li>
 *   <li>提供通用多文件批量上传（{@code POST /common/uploads}），按统一分隔符聚合返回批量文件访问路径与元信息；</li>
 *   <li>提供本地静态资源受控下载（{@code GET /common/download/resource}），将带 {@code /profile} 前缀的资源地址映射回服务器磁盘并输出附件流。</li>
 * </ul>
 *
 * <p><b>核心依赖组件与第三方库：</b></p>
 * <ul>
 *   <li>配置组件：{@link ServerConfig}（解析对外完整访问域名，优先读取 {@code doupi.public-url}，否则依据反向代理头或请求信息推导并规范化 {@code doupi.cloud} 的 HTTPS 地址）、
 *       {@link DoupiConfig}（提供本地存储根目录 {@code doupi.profile} 及其上传子目录 {@code /upload}、下载子目录 {@code /download/}）；</li>
 *   <li>文件工具：{@link FileUploadUtils}（文件大小/长度/扩展名白名单校验、内容哈希查找、文件落盘与逻辑路径转换）、
 *       {@link FileUtils}（目录穿越与下载白名单检查、RFC 5987 附件下载响应头设置、流式字节写出、资源前缀剥离与临时文件删除）；</li>
 *   <li>公共支撑：{@link AjaxResult}（统一 JSON 响应载体）、{@link StringUtils}（判空、格式化、截断与拼接工具）；</li>
 *   <li>第三方库：Spring Web MVC（{@code @RestController}、{@code MultipartFile}、{@code MediaType}）、Jakarta Servlet API
 *       （{@code HttpServletRequest}/{@code HttpServletResponse}）、Apache Commons IO（{@code FilenameUtils}）、SLF4J（{@code Logger}）。</li>
 * </ul>
 *
 * <p><b>业务定位、适用场景与安全约束：</b></p>
 * <ul>
 *   <li>作为平台跨业务域的通用文件上传/下载底座，服务于管理后台文印登记的附件与聊天截图上传、通用文件/图片上传组件以及导出文件下载等场景；</li>
 *   <li>权限与认证：本类及所有方法均未声明 {@code @Anonymous} 或 {@code @PreAuthorize}，受 {@code SecurityConfig} 全局规则
 *       （{@code .anyRequest().authenticated()}）约束，访问 {@code /common} 下接口默认需携带有效 JWT 登录态；</li>
 *   <li>静态资源映射：上传后返回的逻辑相对路径以 {@code /profile}（{@code Constants.RESOURCE_PREFIX}）开头，
 *       与 {@code ResourcesConfig#addResourceHandlers} 中映射的物理根目录 {@code DoupiConfig.getProfile()} 保持一致。</li>
 * </ul>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>管理后台 API 封装：{@code doupi-web-admin-react/src/api/edu/record.ts} 中的 {@code uploadFile}（调用 {@code POST /common/upload}）、
 *           {@code checkFileHash}（调用 {@code GET /common/check-hash}）及组合封装 {@code uploadFileSmart}（先预检再按需上传）；</li>
 *       <li>管理后台前端组件与业务页（经由 {@code uploadFileSmart} 间接调用）：
 *           {@code doupi-web-admin-react/src/components/FileDropUpload/index.tsx}、
 *           {@code doupi-web-admin-react/src/components/FileUpload/index.tsx}、
 *           {@code doupi-web-admin-react/src/components/ImageUpload/index.tsx}、
 *           {@code doupi-web-admin-react/src/pages/edu/record/index.tsx}（文印登记附件与截图上传）；</li>
 *       <li>前端自动化回归测试：{@code doupi-web-admin-react/tests/chat-prefill.browser.cjs}（拦截并验证 {@code /common/check-hash} 与 {@code /common/upload} 请求及失败回退逻辑）；</li>
 *       <li>导出下载配套流转：{@code /common/download} 与 {@code com.doupi.common.utils.poi.ExcelUtil#encodingFilename} /
 *           {@code getAbsoluteFile} 写入 {@code DoupiConfig.getDownloadPath()} 的临时导出文件配套协作；
 *           {@code /common/uploads} 与 {@code /common/download/resource} 作为平台通用 HTTP 能力对外提供，当前仓库各端代码暂未见显式静态引用。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>
 *     <ul>
 *       <li>配置与域名解析：{@link DoupiConfig}、{@link ServerConfig}；</li>
 *       <li>本地磁盘文件操作与校验：{@link FileUploadUtils}、{@link FileUtils}、{@link FilenameUtils}；</li>
 *       <li>响应构建与字符串工具：{@link AjaxResult}、{@link StringUtils}；</li>
 *       <li>数据存储交互：本控制器不直接操作任何数据库表，所有持久化交互均为本地文件系统 I/O 与 HTTP Servlet 输出流。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/common")
public class CommonController
{
    /** 当前控制器专属 SLF4J 日志记录器，用于记录下载流异常等服务端错误堆栈 */
    private static final Logger log = LoggerFactory.getLogger(CommonController.class);

    /** 服务地址配置组件，用于拼接上传或秒传命中后对外可访问的完整文件 URL 前缀 */
    @Autowired
    private ServerConfig serverConfig;

    /** 批量上传返回多值聚合字符串时使用的统一分隔符（与前端多文件表单字段拆分约定保持一致） */
    private static final String FILE_DELIMITER = ",";

    /**
     * 通用下载请求（从系统临时下载目录读取文件并以二进制附件流写出）
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link FileUtils#checkAllowDownload(String)} 校验文件名合法性，拦截包含 {@code ..} 的目录穿越字符及不在允许扩展名白名单内的文件；</li>
     *   <li>剥离文件名中首个下划线（{@code _}）及之前的临时前缀（兼容 {@code ExcelUtil#encodingFilename} 生成的 {@code <UUID>_<业务名>.xlsx} 格式），
     *       并在最前面拼接当前毫秒时间戳生成客户端保存文件名 {@code realFileName}；</li>
     *   <li>拼接服务端临时下载根目录 {@link DoupiConfig#getDownloadPath()} 与 {@code fileName} 得到物理文件路径 {@code filePath}；</li>
     *   <li>设置响应 MIME 类型为 {@code application/octet-stream}，并通过 {@link FileUtils#setAttachmentResponseHeader(HttpServletResponse, String)}
     *       写入 RFC 5987 编码的 {@code Content-disposition}、{@code download-filename} 及跨域暴露头 {@code Access-Control-Expose-Headers}；</li>
     *   <li>通过 {@link FileUtils#writeBytes(String, java.io.OutputStream)} 将本地文件分块写入 HTTP 响应输出流并关闭流；</li>
     *   <li>若 {@code delete} 为 {@code true}，则在流写出完成后立即删除磁盘上的该临时文件，避免下载目录堆积。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验：</b></p>
     * <ul>
     *   <li>事务：不涉及数据库操作，无 {@code @Transactional}；</li>
     *   <li>权限：无方法级 {@code @PreAuthorize}/{@code @Anonymous}，由 {@code SecurityConfig} 默认要求已认证用户（有效 JWT）访问；</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，通过 {@link FileUtils#checkAllowDownload(String)} 执行路径安全与扩展名白名单校验。</li>
     * </ul>
     *
     * <p><b>异常处理与边界情况：</b></p>
     * <ul>
     *   <li>内部可能触发非法文件名校验异常（主动抛出 {@code Exception}）、文件不存在（{@code FileNotFoundException}）、
     *       流读写异常（{@code IOException}）或响应头编码异常（{@code UnsupportedEncodingException}）；</li>
     *   <li>空值与边界：{@code fileName} 为空或含 {@code ..} 时会被白名单检查拦截；若 {@code fileName} 不含 {@code _}，
     *       {@code indexOf("_")} 返回 {@code -1}，加 1 后从索引 {@code 0} 截取从而保留完整原文件名；
     *       {@code delete} 为包装类型 {@code Boolean}，若未传参（{@code null}）则在 {@code if (delete)} 自动拆箱时触发 {@code NullPointerException}；</li>
     *   <li>捕获策略：所有异常均在方法内部被 {@code catch (Exception e)} 吞掉并仅通过 {@code log.error} 记录堆栈，不向前端返回 JSON 响应体
     *       （因响应流可能已写入部分字节，无法再切换为文本响应）。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：客户端通过 HTTP 请求 {@code GET /common/download?fileName=...&delete=...} 触发
     *       （配套消费 {@code ExcelUtil#encodingFilename} / {@code ExcelUtil#getAbsoluteFile} 生成于 {@code DoupiConfig.getDownloadPath()} 的临时文件）；</li>
     *   <li>内部依赖：{@link FileUtils#checkAllowDownload(String)} → {@link StringUtils#format(String, Object...)} →
     *       {@link DoupiConfig#getDownloadPath()} → {@link FileUtils#setAttachmentResponseHeader(HttpServletResponse, String)} →
     *       {@link FileUtils#writeBytes(String, java.io.OutputStream)} → {@link FileUtils#deleteFile(String)}；</li>
     *   <li>下游交互：读取服务器本地磁盘目录 {@code {doupi.profile}/download/{fileName}}，按需删除该磁盘文件，并向 {@link HttpServletResponse} 输出二进制字节流；无数据库表交互；</li>
     *   <li>返回流向：方法返回 {@code void}，文件内容直接以 HTTP 二进制流响应给浏览器/客户端触发附件保存。</li>
     * </ul>
     *
     * @param fileName 待下载的文件名称（位于 {@code DoupiConfig.getDownloadPath()} 目录下，不得包含 {@code ..} 且扩展名须在 {@code MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION} 白名单内）
     * @param delete   下载完成后是否删除服务端源文件（{@code true} 删除，{@code false} 保留；注意传 {@code null} 会在条件判断拆箱时触发 NPE 并记录错误日志）
     * @param response HTTP 响应对象，用于设置二进制下载响应头并输出文件字节流
     * @param request  HTTP 请求对象（保留为 Spring MVC 入口参数，当前方法体未直接使用）
     */
    @GetMapping("/download")
    public void fileDownload(String fileName, Boolean delete, HttpServletResponse response, HttpServletRequest request)
    {
        try
        {
            // 先执行路径穿越（..）与扩展名白名单校验，防止通过任意文件名读取服务器敏感文件
            if (!FileUtils.checkAllowDownload(fileName))
            {
                throw new Exception(StringUtils.format("文件名称({})非法，不允许下载。 ", fileName));
            }
            // 剥离导出工具生成的 "<UUID>_" 前缀（若不含 "_" 则 indexOf 返回 -1，+1 后恰好从 0 开始保留原名），再加时间戳避免客户端保存重名
            String realFileName = System.currentTimeMillis() + fileName.substring(fileName.indexOf("_") + 1);
            // 固定限定在系统下载临时目录内定位文件，隔离其他业务目录
            String filePath = DoupiConfig.getDownloadPath() + fileName;

            // 声明为通用二进制流并附带附件下载头，促使浏览器弹窗下载且正确解析中文文件名及跨域自定义头
            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            FileUtils.setAttachmentResponseHeader(response, realFileName);
            // 流式拷贝磁盘文件到 HTTP 响应流，writeBytes 内部 finally 块会统一关闭输入流与输出流
            FileUtils.writeBytes(filePath, response.getOutputStream());
            // 必须在响应流完整写出之后再清理临时文件，防止边读边删或提前删除导致下载残缺
            if (delete)
            {
                FileUtils.deleteFile(filePath);
            }
        }
        catch (Exception e)
        {
            // 流式下载过程中响应可能已提交，无法再安全输出 JSON 错误体，此处统一记录服务端异常日志以便排查
            log.error("下载文件失败", e);
        }
    }

    /**
     * 相同文件秒传预检接口（0 流量秒传探测）
     *
     * <p>前端计算文件 SHA-256 哈希后先发起本轻量 GET 预检请求：若服务端已存在相同内容的文件，则直接返回已有文件的完整 URL
     * 与路径元信息，客户端可跳过文件体传输直接完成“0 流量秒传”；若未命中则返回 {@code found=false} 指示前端继续走正常上传流程。</p>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>校验 {@code fileHash} 非空；若为空直接短路返回失败结果 {@code AjaxResult.error("文件哈希不能为空")}；</li>
     *   <li>确定目标文件扩展名 {@code ext}：优先使用入参 {@code extension}；若其为空且传入了 {@code originalFilename}，
     *       则回退调用 {@link FilenameUtils#getExtension(String)} 从原始文件名中提取扩展名；</li>
     *   <li>校验最终提取到的 {@code ext} 非空；若仍为空则返回 {@code AjaxResult.error("无法识别文件扩展名")}；</li>
     *   <li>读取本地上传根路径 {@link DoupiConfig#getUploadPath()}，调用 {@link FileUploadUtils#findByHash(String, String, String)}
     *       依次探测全局永久去重目录（{@code hash/{fileHash}.{ext}}）与当天历史日期目录（{@code yyyy/MM/dd/{fileHash}.{ext}}），
     *       且校验目标文件存在且字节数大于 0；</li>
     *   <li>若命中已有文件：拼接 {@link ServerConfig#getUrl()} + {@code existingFileName} 得到可访问完整 {@code url}，
     *       组装包含 {@code found=true}、{@code deduplicated=true} 及完整文件元信息的成功 {@link AjaxResult} 返回；</li>
     *   <li>若未命中：返回 {@code AjaxResult.success()} 并附带 {@code found=false}、{@code deduplicated=false}，通知前端进入实体上传阶段。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验：</b></p>
     * <ul>
     *   <li>事务：纯只读磁盘探测，不涉及数据库事务，无 {@code @Transactional}；</li>
     *   <li>权限：无方法级 {@code @PreAuthorize}/{@code @Anonymous}，由 {@code SecurityConfig} 默认要求已登录态（有效 JWT）访问；</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，通过 {@link StringUtils#isEmpty(String)} 手动完成必填校验与兜底提取。</li>
     * </ul>
     *
     * <p><b>异常处理与边界情况：</b></p>
     * <ul>
     *   <li>异常触发与捕获：方法签名声明 {@code throws Exception}，但内部通过 {@code try-catch (Exception e)} 兜底捕获全部异常
     *       （如磁盘路径解析 {@code IOException} 等），统一转换为 {@code AjaxResult.error(e.getMessage())} 返回，不会向容器抛出未捕获异常；</li>
     *   <li>空值与边界：{@code fileHash} 为空或无法推导出有效 {@code ext} 时均返回业务错误（code=500）；
     *       {@code originalFilename} 可为空（命中时原样透传到返回 JSON 的 {@code originalFilename} 字段）；
     *       对于 0 字节残缺文件，{@code findByHash} 中 {@code length() > 0} 条件会判定为未命中以避免秒传损坏文件；</li>
     *   <li>并发场景：预检未命中后与实际上传之间存在时间窗口，后续 {@code POST /common/upload} 仍会再次执行哈希探测兜底防重。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>管理后台 {@code doupi-web-admin-react/src/api/edu/record.ts#checkFileHash}（由同文件 {@code uploadFileSmart} 在计算 SHA-256 后优先调用）；</li>
     *       <li>经由 {@code uploadFileSmart} 间接调用的组件/页面：{@code FileDropUpload}、{@code FileUpload}、{@code ImageUpload}、{@code pages/edu/record/index.tsx}；</li>
     *       <li>自动化测试：{@code doupi-web-admin-react/tests/chat-prefill.browser.cjs}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)} / {@link StringUtils#isNotEmpty(String)} →
     *       {@link FilenameUtils#getExtension(String)} → {@link DoupiConfig#getUploadPath()} →
     *       {@link FileUploadUtils#findByHash(String, String, String)} → {@link ServerConfig#getUrl()} →
     *       {@link FileUtils#getName(String)} → {@link AjaxResult}；</li>
     *   <li>下游交互：只读检查服务器本地磁盘 {@code {doupi.profile}/upload/hash/{fileHash}.{ext}} 与当日日期目录文件是否存在且非空；无数据库表交互；</li>
     *   <li>返回流向：序列化为 JSON 返回给前端 {@code uploadFileSmart}；命中时直接复用 {@code url}/{@code fileName} 跳过上传，未命中或失败时前端降级继续调用 {@code POST /common/upload}。</li>
     * </ul>
     *
     * @param fileHash         文件内容哈希值（前端按 SHA-256 计算的十六进制字符串），必填，为空时直接返回错误
     * @param extension        文件扩展名（不含前导点号，如 {@code "png"}、{@code "pdf"}），可选；为空时自动从 {@code originalFilename} 回退提取
     * @param originalFilename 前端上传前的原始文件名（如 {@code "试卷A.pdf"}），可选；用于 {@code extension} 缺失时的后缀兜底，并在秒传命中时回显到响应字段
     * @return {@link AjaxResult} 统一响应：
     *         <ul>
     *           <li><b>秒传命中（code=200）：</b>{@code found=true}、{@code deduplicated=true}、{@code url}（完整访问链接）、
     *               {@code fileName}（以 {@code /profile} 开头的逻辑相对路径）、{@code newFileName}（纯文件名）、{@code originalFilename}（原始文件名）；</li>
     *           <li><b>秒传未命中（code=200）：</b>{@code found=false}、{@code deduplicated=false}；</li>
     *           <li><b>参数校验失败或异常（code=500）：</b>{@code code=500}、{@code msg} 为具体错误原因。</li>
     *         </ul>
     * @throws Exception 方法签名声明抛出异常，但方法体内已由 {@code try-catch} 完整捕获并转为 {@link AjaxResult#error(String)}
     */
    @GetMapping("/check-hash")
    public AjaxResult checkFileHash(String fileHash, String extension, String originalFilename) throws Exception
    {
        try
        {
            // 缺少内容哈希无法构造秒传索引路径，直接短路失败避免无意义的磁盘探测
            if (StringUtils.isEmpty(fileHash))
            {
                return AjaxResult.error("文件哈希不能为空");
            }
            String ext = extension;
            // 兼容只传原始文件名而未单独拆分 extension 的客户端调用，利用 FilenameUtils 自动提取后缀
            if (StringUtils.isEmpty(ext) && StringUtils.isNotEmpty(originalFilename))
            {
                ext = FilenameUtils.getExtension(originalFilename);
            }
            // 服务端哈希文件按 "{hash}.{ext}" 归档，缺少扩展名无法精确定位目标文件
            if (StringUtils.isEmpty(ext))
            {
                return AjaxResult.error("无法识别文件扩展名");
            }

            // 读取上传存储根目录并按哈希查找（优先匹配全局 hash/ 跨天目录，其次兼容当日日期目录）
            String filePath = DoupiConfig.getUploadPath();
            String existingFileName = FileUploadUtils.findByHash(filePath, fileHash, ext);
            if (StringUtils.isNotEmpty(existingFileName))
            {
                // 命中秒传时返回与 /common/upload 完全对齐的字段结构，便于前端无缝复用同一套上传结果处理逻辑
                String url = serverConfig.getUrl() + existingFileName;
                AjaxResult ajax = AjaxResult.success();
                ajax.put("found", true);
                ajax.put("deduplicated", true);
                ajax.put("url", url);
                ajax.put("fileName", existingFileName);
                ajax.put("newFileName", FileUtils.getName(existingFileName));
                ajax.put("originalFilename", originalFilename);
                return ajax;
            }

            // 未命中属于正常预检结果，返回成功态配合 found=false 引导前端继续发起实体上传请求
            AjaxResult ajax = AjaxResult.success();
            ajax.put("found", false);
            ajax.put("deduplicated", false);
            return ajax;
        }
        catch (Exception e)
        {
            // 捕获磁盘 I/O 等意外异常并返回统一错误结构，前端预检失败时会自动降级为普通上传
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 通用上传请求（单文件上传，支持内容哈希秒传去重）
     *
     * <p>支持同文件秒传与永久去重：若前端在表单中一并传入 {@code fileHash}（文件内容哈希），服务端会先在本地哈希库中二次核验，
     * 命中时直接返回已有文件链接而不重复写入磁盘；未命中则校验文件长度、大小与允许扩展名后落盘保存。</p>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>获取系统文件上传根目录 {@link DoupiConfig#getUploadPath()}（{@code {doupi.profile}/upload}）；</li>
     *   <li>若入参 {@code fileHash} 非空，先通过 {@link FileUploadUtils#getExtension(MultipartFile)} 提取文件后缀并调用
     *       {@link FileUploadUtils#findByHash(String, String, String)} 查找已有同哈希文件；若命中则直接拼接 {@link ServerConfig#getUrl()}
     *       并组装包含 {@code deduplicated=true} 的成功 {@link AjaxResult} 立即返回，跳过磁盘写入；</li>
     *   <li>未命中秒传（或未传 {@code fileHash}）时，调用 {@link FileUploadUtils#upload(String, MultipartFile, String)} 执行落盘：
     *       <ul>
     *         <li>校验原文件名长度不超过 {@code DEFAULT_FILE_NAME_LENGTH}（500 字符）、文件大小不超过 {@code DEFAULT_MAX_SIZE}（100MB）及扩展名在 {@code MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION} 白名单内；</li>
     *         <li>当 {@code fileHash} 非空时，保存至全局去重目录 {@code hash/{fileHash}.{ext}}（若目标已存在则不覆盖），供后续跨天永久秒传；</li>
     *         <li>当 {@code fileHash} 为空时，自动回退至按日分目录 + 序列号命名策略（{@code yyyy/MM/dd/{baseName}_{seq}.{ext}}）；</li>
     *       </ul>
     *   </li>
     *   <li>将落盘后返回的逻辑相对路径（{@code /profile/upload/...}）与 {@link ServerConfig#getUrl()} 拼接为完整外链 {@code url}，
     *       组装 {@code url}、{@code fileName}、{@code newFileName}、{@code originalFilename} 返回给调用方。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验：</b></p>
     * <ul>
     *   <li>事务：纯文件 I/O 操作，不涉及数据库事务，无 {@code @Transactional}；</li>
     *   <li>权限：无方法级 {@code @PreAuthorize}/{@code @Anonymous}，由 {@code SecurityConfig} 默认要求已登录态（有效 JWT）访问；</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}；文件长度、大小及扩展名白名单校验全部委托给 {@link FileUploadUtils#upload(String, MultipartFile, String)} 内部完成。</li>
     * </ul>
     *
     * <p><b>异常处理与边界情况：</b></p>
     * <ul>
     *   <li>异常触发与捕获：内部可能触发 {@code FileNameLengthLimitExceededException}（文件名超长）、{@code FileSizeLimitExceededException}（超过 100MB）、
     *       {@code InvalidExtensionException}（非法扩展名）、{@code IOException}（磁盘写入失败）或 {@code NullPointerException}（如 {@code file} 为 {@code null}）；
     *       均由 {@code try-catch (Exception e)} 统一捕获并转为 {@code AjaxResult.error(e.getMessage())} 返回；</li>
     *   <li>空值与边界：{@code fileHash} 允许为空（此时跳过秒传逻辑按普通日期目录保存）；若 {@code file} 为 {@code null} 或无原始文件名且无有效 Content-Type，
     *       会在 {@code FileUploadUtils} 内部抛出空指针并被统一兜底返回失败；</li>
     *   <li>并发场景：若两个请求同时上传同哈希新文件，{@link FileUploadUtils#upload(String, MultipartFile, String)} 内部会在写入前再次判断 {@code !desc.exists()}，降低重复写盘风险。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>管理后台 {@code doupi-web-admin-react/src/api/edu/record.ts#uploadFile}（由 {@code uploadFileSmart} 在秒传预检未命中或预检异常降级后发起，客户端超时配置为 180 秒以支持大文件）；</li>
     *       <li>管理后台组件与业务页（经由 {@code uploadFileSmart} 间接调用）：{@code FileDropUpload}、{@code FileUpload}、{@code ImageUpload}、{@code pages/edu/record/index.tsx}；</li>
     *       <li>自动化回归测试：{@code doupi-web-admin-react/tests/chat-prefill.browser.cjs}（模拟 500 失败验证附件阻断保存行为）。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@link DoupiConfig#getUploadPath()} → {@link StringUtils#isNotEmpty(String)} →
     *       {@link FileUploadUtils#getExtension(MultipartFile)} → {@link FileUploadUtils#findByHash(String, String, String)} →
     *       {@link FileUploadUtils#upload(String, MultipartFile, String)} → {@link ServerConfig#getUrl()} →
     *       {@link FileUtils#getName(String)} → {@link AjaxResult}；</li>
     *   <li>下游交互：读写服务器本地磁盘 {@code {doupi.profile}/upload/hash/{fileHash}.{ext}} 或 {@code {doupi.profile}/upload/{yyyy/MM/dd}/{name}_{seq}.{ext}}；无数据库表交互；</li>
     *   <li>返回流向：JSON 返回至前端 {@code uploadFileSmart} 及调用页面，用于即时预览附件并把 {@code url}/{@code fileName} 持久化到文印登记等业务表单中。</li>
     * </ul>
     *
     * @param file     表单上传的单个文件对象（{@code multipart/form-data} 中的 {@code file} 字段），必填，大小上限默认 100MB 且扩展名须符合白名单
     * @param fileHash 文件内容哈希值（可选，通常由前端计算 SHA-256 传入）；非空时启用去重秒传与 {@code hash/} 永久归档，为空时按日期目录常规落盘
     * @return {@link AjaxResult} 统一响应：
     *         <ul>
     *           <li><b>成功（code=200）：</b>{@code url}（含协议域名的完整外链）、{@code fileName}（{@code /profile/...} 逻辑相对路径）、
     *               {@code newFileName}（服务端存储纯文件名）、{@code originalFilename}（用户上传原始文件名）；若命中服务端二次去重则额外包含 {@code deduplicated=true}；</li>
     *           <li><b>失败（code=500）：</b>{@code code=500}，{@code msg} 为校验失败或 I/O 异常提示。</li>
     *         </ul>
     * @throws Exception 方法签名声明抛出异常，但方法体内已通过 {@code try-catch} 捕获并转为 {@link AjaxResult#error(String)} 返回
     */
    @PostMapping("/upload")
    public AjaxResult uploadFile(MultipartFile file, String fileHash) throws Exception
    {
        try
        {
            // 上传文件路径（指向 {doupi.profile}/upload，后续再区分 hash/ 去重子目录或按日目录）
            String filePath = DoupiConfig.getUploadPath();

            // 同文件秒传兜底：兼容跳过 /check-hash 直接带哈希上传的调用方，及并发窗口内已被其他请求先落盘的场景，避免重复占用磁盘
            if (StringUtils.isNotEmpty(fileHash))
            {
                // 通过 FileUploadUtils.getExtension 提取后缀（优先取文件名后缀，缺失时按 Content-Type 映射），确保与归档扩展名一致
                String existingFileName = FileUploadUtils.findByHash(filePath, fileHash, FileUploadUtils.getExtension(file));
                if (StringUtils.isNotEmpty(existingFileName))
                {
                    // 命中已有文件：直接复用已有相对路径拼装完整外链并标记 deduplicated=true，不再执行 file.transferTo
                    String url = serverConfig.getUrl() + existingFileName;
                    AjaxResult ajax = AjaxResult.success();
                    ajax.put("url", url);
                    ajax.put("fileName", existingFileName);
                    ajax.put("newFileName", FileUtils.getName(existingFileName));
                    ajax.put("originalFilename", file.getOriginalFilename());
                    ajax.put("deduplicated", true);
                    return ajax;
                }
            }

            // 上传并返回新文件名称（带 fileHash 时归档至 hash/ 目录供后续跨天永久秒传；不带则走日期目录 + 序列号命名）
            String fileName = FileUploadUtils.upload(filePath, file, fileHash);
            // 同时返回完整 url（前端即时渲染/下载）与相对 fileName（业务表持久化，避免域名变更导致历史路径失效）
            String url = serverConfig.getUrl() + fileName;
            AjaxResult ajax = AjaxResult.success();
            ajax.put("url", url);
            ajax.put("fileName", fileName);
            ajax.put("newFileName", FileUtils.getName(fileName));
            ajax.put("originalFilename", file.getOriginalFilename());
            return ajax;
        }
        catch (Exception e)
        {
            // 统一将文件大小超限、非法扩展名或磁盘读写异常转换为前端可识别的 500 错误响应
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 通用上传请求（多文件批量上传）
     *
     * <p>顺序接收前端提交的多个 {@link MultipartFile} 并逐一校验落盘，最终将所有文件的访问链接、逻辑路径、
     * 存储文件名及原始文件名按相同顺序以英文逗号（{@link #FILE_DELIMITER}）拼接返回。</p>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>获取系统文件上传根目录 {@link DoupiConfig#getUploadPath()}；</li>
     *   <li>初始化四个有序集合 {@code urls}、{@code fileNames}、{@code newFileNames}、{@code originalFilenames}，保证四类元数据索引一一对应；</li>
     *   <li>遍历 {@code files} 列表，逐个调用 {@link FileUploadUtils#upload(String, MultipartFile)} 完成默认扩展名白名单校验、
     *       大小/文件名长度校验并按日期目录 + 序列号命名策略落盘；</li>
     *   <li>将每个文件返回的逻辑相对路径与 {@link ServerConfig#getUrl()} 拼接为完整外链，并依次收集四项元信息；</li>
     *   <li>遍历完成后，使用 {@link StringUtils#join(Iterable, String)} 与 {@link #FILE_DELIMITER}（{@code ","}）将四个列表拼接为字符串并放入 {@link AjaxResult} 返回。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验：</b></p>
     * <ul>
     *   <li>事务：纯文件 I/O 操作，不涉及数据库事务，无 {@code @Transactional}；</li>
     *   <li>权限：无方法级 {@code @PreAuthorize}/{@code @Anonymous}，由 {@code SecurityConfig} 默认要求已登录态（有效 JWT）访问；</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，单文件长度/大小/扩展名白名单校验委托给 {@link FileUploadUtils#upload(String, MultipartFile)}。</li>
     * </ul>
     *
     * <p><b>异常处理与边界情况：</b></p>
     * <ul>
     *   <li>异常触发与捕获：任一文件校验不通过（文件名超长、超出 100MB、非法扩展名）或磁盘写入抛出 {@code IOException} 时，
     *       循环立即中断并进入 {@code catch (Exception e)} 返回 {@code AjaxResult.error(e.getMessage())}；</li>
     *   <li>部分失败边界：批量上传不具备磁盘原子回滚机制，若第 N 个文件失败，前 N-1 个已落盘的文件会保留在磁盘上；</li>
     *   <li>空值边界：若 {@code files} 为 {@code null}，增强 {@code for} 循环会抛出 {@code NullPointerException} 并被捕获返回错误；
     *       若 {@code files} 为空列表，则返回成功态且四个拼接字段均为空字符串 {@code ""}；</li>
     *   <li>分隔符注意：由于结果使用逗号 {@code ","} 拼接，若客户端上传的原始文件名本身包含逗号，前端按逗号拆分 {@code originalFilenames} 时需注意对齐；
     *       本接口不接收 {@code fileHash} 数组，不走秒传去重逻辑。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：通用多文件 HTTP 上传入口 {@code POST /common/uploads}（供需单次表单提交多附件的客户端或工具调用；当前仓库各端前端源码暂未见显式静态引用，单文件组件统一走 {@code uploadFileSmart} → {@code /common/check-hash} + {@code /common/upload}）；</li>
     *   <li>内部依赖：{@link DoupiConfig#getUploadPath()} → {@link FileUploadUtils#upload(String, MultipartFile)} →
     *       {@link ServerConfig#getUrl()} → {@link FileUtils#getName(String)} →
     *       {@link StringUtils#join(Iterable, String)} → {@link AjaxResult}；</li>
     *   <li>下游交互：循环写入服务器本地磁盘 {@code {doupi.profile}/upload/{yyyy/MM/dd}/{baseName}_{seq}.{ext}}；无数据库表交互；</li>
     *   <li>返回流向：以 JSON 响应返回调用方，由前端按逗号拆分获取各文件对应 URL 与路径并用于展示或表单保存。</li>
     * </ul>
     *
     * @param files 表单批量上传的文件列表（{@code multipart/form-data} 中的 {@code files} 字段），每个文件均受默认大小（100MB）及扩展名白名单约束
     * @return {@link AjaxResult} 统一响应：
     *         <ul>
     *           <li><b>成功（code=200）：</b>{@code urls}（逗号分隔的完整外链列表）、{@code fileNames}（逗号分隔的 {@code /profile/...} 相对路径列表）、
     *               {@code newFileNames}（逗号分隔的纯存储文件名列表）、{@code originalFilenames}（逗号分隔的原始文件名列表）；</li>
     *           <li><b>失败（code=500）：</b>{@code code=500}，{@code msg} 为异常原因。</li>
     *         </ul>
     * @throws Exception 方法签名声明抛出异常，但方法体内已由 {@code try-catch} 统一捕获并转为 {@link AjaxResult#error(String)}
     */
    @PostMapping("/uploads")
    public AjaxResult uploadFiles(List<MultipartFile> files) throws Exception
    {
        try
        {
            // 上传文件路径（统一落盘到 {doupi.profile}/upload 下的当日日期目录）
            String filePath = DoupiConfig.getUploadPath();
            // 使用四个有序列表按遍历下标一一对齐收集多文件元信息，避免前端拆分后字段错位
            List<String> urls = new ArrayList<String>();
            List<String> fileNames = new ArrayList<String>();
            List<String> newFileNames = new ArrayList<String>();
            List<String> originalFilenames = new ArrayList<String>();
            for (MultipartFile file : files)
            {
                // 上传并返回新文件名称（批量接口走默认日期 + 序列号命名策略，不启用哈希秒传）
                String fileName = FileUploadUtils.upload(filePath, file);
                String url = serverConfig.getUrl() + fileName;
                urls.add(url);
                fileNames.add(fileName);
                newFileNames.add(FileUtils.getName(fileName));
                originalFilenames.add(file.getOriginalFilename());
            }
            // 按逗号拼接为字符串返回，兼容既有表单组件以逗号分隔存储多附件地址的约定
            AjaxResult ajax = AjaxResult.success();
            ajax.put("urls", StringUtils.join(urls, FILE_DELIMITER));
            ajax.put("fileNames", StringUtils.join(fileNames, FILE_DELIMITER));
            ajax.put("newFileNames", StringUtils.join(newFileNames, FILE_DELIMITER));
            ajax.put("originalFilenames", StringUtils.join(originalFilenames, FILE_DELIMITER));
            return ajax;
        }
        catch (Exception e)
        {
            // 任一文件失败即中断剩余处理并返回统一错误消息（前序已写入磁盘的文件不自动回滚）
            return AjaxResult.error(e.getMessage());
        }
    }

    /**
     * 本地资源通用下载（按 {@code /profile} 逻辑资源路径受控下载服务端本地文件）
     *
     * <p>适用于业务表或前端已保存形如 {@code /profile/upload/2026/.../xxx.pdf} 的逻辑资源地址，
     * 需触发浏览器“附件下载”而非直接预览打开的场景。</p>
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link FileUtils#checkAllowDownload(String)} 校验 {@code resource} 合法性，阻止包含 {@code ..} 的路径穿越攻击及非白名单扩展名访问；</li>
     *   <li>获取系统本地资源物理根目录 {@link DoupiConfig#getProfile()}；</li>
     *   <li>通过 {@link FileUtils#stripPrefix(String)} 剥离资源路径中的逻辑映射前缀 {@code /profile}（{@code Constants.RESOURCE_PREFIX}），
     *       并与物理根目录拼接得到真实磁盘绝对路径 {@code downloadPath}；</li>
     *   <li>通过 {@link StringUtils#substringAfterLast(String, String)} 截取最后一个 {@code "/"} 之后的纯文件名作为客户端下载文件名 {@code downloadName}；</li>
     *   <li>设置响应类型 {@code application/octet-stream} 与 RFC 5987 编码的附件下载头，并通过 {@link FileUtils#writeBytes(String, java.io.OutputStream)}
     *       将文件内容流式写入响应输出流。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验：</b></p>
     * <ul>
     *   <li>事务：纯只读文件 I/O 操作，不涉及数据库事务，无 {@code @Transactional}；</li>
     *   <li>权限：无方法级 {@code @PreAuthorize}/{@code @Anonymous}，由 {@code SecurityConfig} 默认要求已登录态（有效 JWT）访问；</li>
     *   <li>参数校验：未使用 {@code @Validated}/{@code @Valid}，通过 {@link FileUtils#checkAllowDownload(String)} 执行路径穿越与扩展名白名单校验。</li>
     * </ul>
     *
     * <p><b>异常处理与边界情况：</b></p>
     * <ul>
     *   <li>异常触发与捕获：内部可能触发非法资源路径异常（主动抛出 {@code Exception}）、目标文件不存在（{@code FileNotFoundException}）、
     *       流写出异常（{@code IOException}）或响应头编码异常（{@code UnsupportedEncodingException}）；
     *       虽方法签名声明 {@code throws Exception}，但实际全部在 {@code catch (Exception e)} 中捕获并仅写入 {@code log.error}；</li>
     *   <li>空值与路径格式边界：若 {@code resource} 为空、含 {@code ..} 或扩展名不在白名单内则直接拦截；
     *       若 {@code resource} 未包含 {@code /profile} 前缀，{@link FileUtils#stripPrefix(String)} 会返回空串 {@code ""}，
     *       导致 {@code downloadPath} 退化为物理根目录，进而在 {@code writeBytes} 打开目录流时抛出异常并被日志捕获；</li>
     *   <li>与 {@link #fileDownload} 的区别：本接口支持下载 {@code doupi.profile} 根目录下的任意合法子目录资源，且不会删除源文件。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：通用本地资源下载 HTTP 端点 {@code GET /common/download/resource?resource=...}（供前端或业务页面按已存储的 {@code /profile/...} 资源路径发起强制附件下载；当前仓库各端代码暂未见显式静态引用）；</li>
     *   <li>内部依赖：{@link FileUtils#checkAllowDownload(String)} → {@link StringUtils#format(String, Object...)} →
     *       {@link DoupiConfig#getProfile()} → {@link FileUtils#stripPrefix(String)} →
     *       {@link StringUtils#substringAfterLast(String, String)} →
     *       {@link FileUtils#setAttachmentResponseHeader(HttpServletResponse, String)} →
     *       {@link FileUtils#writeBytes(String, java.io.OutputStream)}；</li>
     *   <li>下游交互：只读访问服务器本地磁盘 {@code {doupi.profile}{strippedResource}} 并将字节流写入 {@link HttpServletResponse}；无数据库表交互；</li>
     *   <li>返回流向：方法返回 {@code void}，资源文件以二进制附件流直接输出到客户端触发文件下载保存。</li>
     * </ul>
     *
     * @param resource 待下载资源的逻辑路径（须以 {@code /profile} 开头，如 {@code "/profile/upload/hash/xxx.pdf"}，不得含 {@code ..} 且扩展名须符合白名单）
     * @param request  HTTP 请求对象（保留为 Spring MVC 入口参数，当前方法体未直接使用）
     * @param response HTTP 响应对象，用于设置二进制下载响应头并输出文件字节流
     * @throws Exception 方法签名声明抛出异常，但方法体内所有异常均在 {@code try-catch} 中捕获并记录错误日志
     */
    @GetMapping("/download/resource")
    public void resourceDownload(String resource, HttpServletRequest request, HttpServletResponse response)
            throws Exception
    {
        try
        {
            // 先校验禁止包含 ".." 且扩展名命中允许下载白名单，防止任意本地文件读取漏洞
            if (!FileUtils.checkAllowDownload(resource))
            {
                throw new Exception(StringUtils.format("资源文件({})非法，不允许下载。 ", resource));
            }
            // 本地资源物理根目录（如配置项 doupi.profile）
            String localPath = DoupiConfig.getProfile();
            // 剥离逻辑映射前缀 "/profile" 后再拼接物理根路径，还原服务器磁盘上的真实文件路径
            String downloadPath = localPath + FileUtils.stripPrefix(resource);
            // 仅截取末级纯文件名作为客户端下载名，避免把服务端内部目录结构暴露给浏览器
            String downloadName = StringUtils.substringAfterLast(downloadPath, "/");
            // 以二进制附件流形式输出，强制浏览器执行保存下载并兼容中文文件名与跨域头读取
            response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            FileUtils.setAttachmentResponseHeader(response, downloadName);
            FileUtils.writeBytes(downloadPath, response.getOutputStream());
        }
        catch (Exception e)
        {
            // 下载流阶段无法安全回写 JSON 错误响应，统一记录异常堆栈供服务端排查
            log.error("下载文件失败", e);
        }
    }
}
