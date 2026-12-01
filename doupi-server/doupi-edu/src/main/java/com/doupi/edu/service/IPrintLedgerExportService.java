package com.doupi.edu.service;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import com.doupi.edu.domain.EduPrintRecord;

/**
 * 生产文印双 Sheet 台账导出 Service 接口（专业财务/教务级 Excel 台账生成契约）
 * <p>
 * 所属分层：Service（业务服务接口层，隶属于 {@code doupi-edu} 教务管理模块）
 * <p>
 * 所属模块：教务管理 - 文印台账导出子模块（{@code doupi-edu}）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *   <li>面向文印耗材核算与教务归档需求，定义双 Sheet（Sheet 0「总览」+ Sheet 1「明细」）结构化 Excel（{@code .xlsx}）台账导出能力；</li>
 *   <li>在「总览」Sheet 中按教师聚合统计已完成/待打印次数、已完成份数、8K/16K/其他纸张已完成耗纸、总耗纸与待打印预占张数，并生成底部合计行；</li>
 *   <li>在「明细」Sheet 中按打印时间倒序输出逐条文印流水、正式/模板/预览/错误损耗用纸拆分、状态与数据异常标注，并将有效附件转换为可点击的公网下载超链接，同时内置防 Excel 公式注入转义保护。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库（含实现类侧依赖）：
 * <ul>
 *   <li>Servlet API：{@link HttpServletResponse}、{@link OutputStream}；</li>
 *   <li>领域模型：{@link EduPrintRecord}；</li>
 *   <li>第三方文档库与工具（实现类 {@code PrintLedgerExportServiceImpl}）：Apache POI（{@code XSSFWorkbook}、{@code Sheet}、{@code Hyperlink}、{@code CellRangeAddress} 等）、Spring {@code @Service} 与 {@code @Value("${doupi.public-url:https://doupi.cloud}")}、{@code StringUtils}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * 替代通用单表注解导出工具，为学校文印室提供可直接用于月度耗材对账、教师工作量统计及附件回溯的标准化双表台账；同时拆出纯 {@link OutputStream} 接口方法以支撑无 Servlet 容器环境下的单元测试与本地文件生成。
 * <p>
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ol>
 *       <li>{@code com.doupi.web.controller.edu.EduPrintRecordController#export(HttpServletResponse, EduPrintRecord)}（{@code doupi-admin} 模块，{@code POST /edu/record/export} 接口在查得全量流水后调用 {@link #exportLedger(HttpServletResponse, List)}）；</li>
 *       <li>{@code com.doupi.edu.service.impl.PrintLedgerExportServiceImpl}（本接口在 {@code doupi-edu} 模块中的唯一实现类）；</li>
 *       <li>{@code com.doupi.edu.PrintLedgerExportServiceTest}（单元测试类直接实例化实现类测试 {@link #exportLedgerToStream(OutputStream, List)}）。</li>
 *     </ol>
 *   </li>
 *   <li>下游依赖关系（经由唯一实现类 {@code PrintLedgerExportServiceImpl}）：
 *     <ol>
 *       <li>不直接访问数据库或 Mapper（待导出数据由调用方预先查询传入）；</li>
 *       <li>直接操作 Apache POI {@code XSSFWorkbook} 在内存中构建工作簿，并依据配置 {@code doupi.public-url}（默认 {@code https://doupi.cloud}）规范化拼接原稿附件下载超链接，最终写入响应流或目标输出流。</li>
 *     </ol>
 *   </li>
 * </ul>
 * 
 * @author doupi
 * @date 2026-10-14
 */
public interface IPrintLedgerExportService
{
    /**
     * 导出文印双 Sheet 台账 Excel 到 HTTP 响应流
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>设置响应 {@code Content-Type} 为 {@code application/vnd.openxmlformats-officedocument.spreadsheetml.sheet} 与 {@code UTF-8} 字符编码；</li>
     *   <li>生成带当前时间戳的文件名（{@code 文印耗材用量流水明细台账_yyyyMMddHHmmss.xlsx}），经 URL UTF-8 编码（空格替换为 {@code %20}）写入 {@code Content-disposition} 下载响应头；</li>
     *   <li>获取 {@code response.getOutputStream()} 并委托 {@link #exportLedgerToStream(OutputStream, List)} 构建并写出双 Sheet 工作簿。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及数据库事务（纯内存工作簿生成与流输出）；</li>
     *   <li>权限校验：接口层无注解，由上游 {@code EduPrintRecordController#export} 标注 {@code @PreAuthorize("@ss.hasPermi('edu:record:export')")}；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>{@code list} 为 {@code null} 或空集合时，下游自动兜底为空列表并仍输出含完整表头及全 0 合计行的合法 {@code .xlsx} 文件；</li>
     *   <li>若获取响应流或写入过程中客户端断开连接，抛出 {@link IOException} 向上传递。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code EduPrintRecordController#export(HttpServletResponse, EduPrintRecord)}（{@code POST /edu/record/export}）；</li>
     *   <li>内部依赖：实现类内部委托调用 {@link #exportLedgerToStream(OutputStream, List)}；</li>
     *   <li>下游交互：{@code POST /edu/record/export} → {@code PrintLedgerExportServiceImpl#exportLedger} → {@code exportLedgerToStream} → Apache POI {@code XSSFWorkbook}（无数据库访问）；</li>
     *   <li>返回流向：无返回值（{@code void}），生成的 {@code .xlsx} 字节流直接写入 {@link HttpServletResponse} 响应体下发浏览器下载。</li>
     * </ul>
     * 
     * @param response HTTP 响应对象（非空，用于写入下载头与二进制流）
     * @param list     待导出的文印记录列表（可为 {@code null} 或空列表，已预先按查询条件从数据库拉取）
     * @throws IOException 当获取 {@code response.getOutputStream()} 或写入/刷新 Excel 字节流失败时抛出
     */
    void exportLedger(HttpServletResponse response, List<EduPrintRecord> list) throws IOException;

    /**
     * 导出文印双 Sheet 台账 Excel 到指定的输出流（用于单元测试或文件保存）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code list} 为 {@code null} 则兜底初始化为空集合，创建 {@code XSSFWorkbook} 及统一样式集合（表头、文本、整数、合计、状态标签、超链接）；</li>
     *   <li>构建 Sheet 0「总览」：冻结首行，按教师维度聚合已完成/待打印次数、已完成份数、8K/16K/其他纸张消耗及待打印预占，生成全量合计行并启用自动筛选；</li>
     *   <li>构建 Sheet 1「明细」：按 {@code printTime DESC, printId DESC}（空时间排最后）排序，逐行计算正式/模板/预览/登记/错误损耗/合计耗纸（已作废单据明细数值清零），自动标注「名称缺失／待核实」及数据异常说明，对文本列执行防公式注入前缀转义，并将有效附件规范化为可点击下载超链接；</li>
     *   <li>将工作簿写入 {@code outputStream} 并刷新缓冲区（依托 try-with-resources 关闭 {@code XSSFWorkbook}，不关闭外部传入的 {@code outputStream}）。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 校验标注说明：
     * <ul>
     *   <li>事务：不涉及数据库事务（纯内存装配与流写入）；</li>
     *   <li>权限校验：接口层无注解（通过 {@link #exportLedger(HttpServletResponse, List)} 间接调用时受导出权限控制，或由单元测试直接调用）；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>空数据与脏数据防御：支持 {@code list == null}、空列表、时间为空、教师/印刷名称缺失以及公式字符开头文本（{@code =}/{@code +}/{@code -}/{@code @} 等自动前置单引号防止 Excel 公式注入）；</li>
     *   <li>超链接规范化：仅对可公网访问或站内 {@code /profile/} 路径生成超链接（历史内网 IP 自动归一为 {@code https://doupi.cloud}），过滤微信本地相对路径防止生成死链；</li>
     *   <li>异常场景：写入或刷新 {@code outputStream} 失败时抛出 {@link IOException}；传入 {@code outputStream == null} 时底层写出阶段会抛出 {@code NullPointerException}。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PrintLedgerExportServiceImpl#exportLedger(HttpServletResponse, List)}（HTTP 导出链路）、{@code PrintLedgerExportServiceTest}（单元测试直接调用）；</li>
     *   <li>内部依赖：实现类私有方法 {@code buildOverviewSheet}、{@code buildDetailsSheet} 及公式防护/超链接规范化/样式辅助类；</li>
     *   <li>下游交互：{@code PrintLedgerExportServiceImpl#exportLedgerToStream} → Apache POI {@code XSSFWorkbook#write(OutputStream)}（无数据库与外部 HTTP 调用）；</li>
     *   <li>返回流向：无返回值（{@code void}），Excel 二进制内容直接写入调用方提供的 {@link OutputStream}（HTTP 响应流、文件流或内存字节流）。</li>
     * </ul>
     * 
     * @param outputStream 目标输出流（非空，由调用方负责生命周期关闭）
     * @param list         待导出的文印记录列表（可为 {@code null} 或空集合）
     * @throws IOException 当 {@code XSSFWorkbook} 写入或刷新输出流发生 I/O 错误时抛出
     */
    // 独立暴露纯 OutputStream 方法，使导出排版与统计逻辑可在不依赖 Servlet 容器的单元测试中直接验证
    void exportLedgerToStream(OutputStream outputStream, List<EduPrintRecord> list) throws IOException;
}
