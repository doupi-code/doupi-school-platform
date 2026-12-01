package com.doupi.edu.domain.dto;

import java.io.Serializable;

/**
 * 文档文件解析结果 DTO（用于文印登记时自动解析原稿页数与源纸张规格）。
 *
 * <p><b>所属分层</b>：Entity/Domain/DTO/VO（纯接口响应传输对象，不直接映射数据库表）
 * <p><b>所属模块</b>：doupi-edu（教务与文印管理模块）
 *
 * <p><b>核心职责与功能定位</b>：
 * <ul>
 *   <li>作为文档页数与版面纸型分析能力的统一出参载体，屏蔽 PDF、Word（{@code .docx}/{@code .docm}/{@code .doc}）、
 *       Excel（{@code .xlsx}/{@code .xlsm}/{@code .xls}）等多种底层文档格式的解析差异。</li>
 *   <li>向文印登记前端返回文档原始页数、检测到的源纸张规格、解析成功标识及友好提示/错误信息，
 *       支持前端自动预填页数并结合目标印刷纸型完成耗纸数换算（例如 A4/16K 折算 8K 的 2 合 1 换算）。</li>
 * </ul>
 *
 * <p><b>依赖组件与第三方库</b>：
 * <ul>
 *   <li>本类自身仅依赖 JDK 标准接口 {@link java.io.Serializable}，支持跨层传输与序列化兼容。</li>
 *   <li>其实例由 {@code DocumentPageAnalyzer}（底层依赖 Apache PDFBox 与 Apache POI）解析文档后构造并填充。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景</b>：
 * 适用于校园文印登记场景下，行政或文印人员上传待印电子原稿后，服务端即时分析文档页数与纸型并回填登记表单；
 * 当文档元数据滞后（如 WPS/题库导出未更新页数）或格式不受支持时，通过 {@code parseable} 与 {@code msg} 提示人工核对或手动输入。
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方</b>：
 *     <ol>
 *       <li>{@code EduPrintRecordController#analyzeDocument(MultipartFile)}（{@code POST /edu/record/analyze-document}，
 *           需具备 {@code edu:record:add} 权限）：接收前端上传的文档并包装为 {@code AjaxResult} 返回。</li>
 *       <li>{@code IEduOcrService#analyzeDocument(MultipartFile)} 及其实现
 *           {@code EduOcrServiceImpl#analyzeDocument(MultipartFile)}：作为服务层入口透传返回本 DTO。</li>
 *       <li>{@code DocumentPageAnalyzer#analyze(MultipartFile)} 及其内部各格式解析方法
 *           （{@code analyzePdf}、{@code analyzeDocx}、{@code analyzeDocxXmlParts}、{@code analyzeDoc}、
 *           {@code analyzeXlsx}、{@code analyzeXls}）：创建并填充本 DTO 实例。</li>
 *       <li>单元测试 {@code DocumentPageAnalyzerTest}：在多类 Word/PDF 解析用例中断言本 DTO 字段值。</li>
 *     </ol>
 *   </li>
 *   <li><b>下游依赖</b>：无内部业务类依赖、无 Mapper/数据库表交互、无外部接口调用。</li>
 * </ul>
 */
public class DocumentAnalysisResult implements Serializable
{
    /** 序列化版本号，用于保障 DTO 在跨进程传输或缓存反序列化时的结构兼容性 */
    private static final long serialVersionUID = 1L;

    /**
     * 解析出的文档原始页数（解析失败或无法识别时为 {@code null}）。
     *
     * <p><b>业务含义与取值说明</b>：
     * <ul>
     *   <li>PDF（{@code .pdf}）：文档真实总页数（正整数或 0）。</li>
     *   <li>新版 Word（{@code .docx}/{@code .docm}）：综合 {@code docProps/app.xml}、{@code word/document.xml}
     *       分页标记或正文版面高度估算出的页数；均无法判定时为 {@code null}。</li>
     *   <li>老版 Word（{@code .doc}）：优先取 OLE2 SummaryInformation 页数，若元数据滞后则按行数/字符数估算。</li>
     *   <li>Excel（{@code .xlsx}/{@code .xlsm}/{@code .xls}）：工作簿中的工作表（sheet）数量。</li>
     * </ul>
     * <p><b>对应数据库字段</b>：无直接映射（本类为非持久化 DTO，前端拿到后可用于预填文印登记页数）。
     */
    private Integer pageCount;

    /**
     * 检测到的文档源纸张规格（检测不到或该文档类型无纸张概念时为 {@code null}）。
     *
     * <p><b>字典/枚举取值说明</b>（由 {@code DocumentPageAnalyzer#detectPaperType} 归一化产出）：
     * <ul>
     *   <li>{@code "A4"}：标准 A4（210×297mm）、Letter（215.9×279.4mm）及 Word 默认兜底纸型（含 {@code .doc} 默认值）。</li>
     *   <li>{@code "A3"}：标准 A3（297×420mm）。</li>
     *   <li>{@code "8K"}：8 开纸张（约 260/270×370/390mm）。</li>
     *   <li>{@code "16K"}：16 开纸张及归类于 16K 的 B5（176×250mm / 182×257mm），用于正确参与 8K 2 合 1 折算。</li>
     *   <li>{@code null}：Excel 工作簿无物理纸张概念、PDF 首页尺寸不在容差范围内，或解析失败。</li>
     * </ul>
     * <p><b>对应数据库字段</b>：无直接映射（仅用于前端换算目标印刷纸型与总耗纸数）。
     */
    private String sourcePaperType;

    /**
     * 文档是否成功进入可解析状态。
     *
     * <p><b>枚举取值说明</b>：
     * <ul>
     *   <li>{@code true}：文件格式受支持且已完成解析（注意：部分场景如 Word 元数据缺失时 {@code pageCount} 仍可能为 {@code null}，
     *       调用方需结合 {@code pageCount} 与 {@code msg} 提示用户手动核对）。</li>
     *   <li>{@code false}：文件为空、扩展名不支持、文件损坏或解析抛出异常。</li>
     * </ul>
     * <p><b>对应数据库字段</b>：无直接映射。
     */
    // 默认保守初始化为 false，确保任何未显式标记成功的实例都不会被调用方误判为解析成功
    private Boolean parseable = false;

    /**
     * 面向前端展示的解析状态提示或失败原因说明。
     *
     * <p><b>典型取值说明</b>：
     * <ul>
     *   <li>成功精确识别：如 {@code "已识别 PDF 页数"}、{@code "已识别 Word 页数"}、{@code "已按工作表数量识别页数"}。</li>
     *   <li>估算提醒：如 {@code "Word 元数据未更新，已按正文版面估算页数，请核对打印预览"}，引导文印员复核。</li>
     *   <li>失败原因：如 {@code "文件为空"}、{@code "不支持的文件格式：xxx"}、{@code "解析失败：xxx"}。</li>
     * </ul>
     * <p><b>对应数据库字段</b>：无直接映射。
     */
    private String msg;

    /**
     * 获取解析出的文档原始页数。
     *
     * <p><b>业务步骤</b>：直接返回当前实例维护的 {@link #pageCount} 字段值，无额外计算或状态变更。
     * <p><b>事务 / 权限 / 参数校验</b>：无事务（非 {@code @Transactional}）；无方法级权限注解；无入参校验。
     * <p><b>边界与异常处理</b>：不抛出异常；当文档解析失败或 Word 无法提取有效页数时返回 {@code null}，
     * 线程安全依赖调用方对 DTO 实例的封闭使用（常规场景为单请求内创建并序列化，无并发写竞争）。
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方</b>：
     *     {@code POST /edu/record/analyze-document}（{@code EduPrintRecordController#analyzeDocument}）返回
     *     {@code AjaxResult} 时的 Jackson JSON 序列化器；单元测试 {@code DocumentPageAnalyzerTest} 中各断言方法。</li>
     *   <li><b>内部依赖</b>：无。</li>
     *   <li><b>下游交互</b>：无数据库表或外部接口交互。</li>
     *   <li><b>返回流向</b>：序列化为 JSON 响应字段 {@code data.pageCount} 返回给文印登记前端，用于自动回填页数并换算耗纸数。</li>
     * </ul>
     *
     * @return 解析得到的文档页数（Excel 为工作表数量）；解析失败或未能识别时返回 {@code null}
     */
    public Integer getPageCount()
    {
        return pageCount;
    }

    /**
     * 设置解析出的文档原始页数。
     *
     * <p><b>业务步骤</b>：将文档解析器提取或估算出的页数写入当前 DTO 实例的 {@link #pageCount} 字段。
     * <p><b>事务 / 权限 / 参数校验</b>：无事务；无权限校验注解；不做非负或范围校验，由上游解析器保证语义合法性。
     * <p><b>边界与异常处理</b>：不抛出异常；允许传入 {@code null} 表示未能识别出有效页数（如 Word 缺失全部页数线索）。
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方</b>：
     *     {@code POST /edu/record/analyze-document}（{@code EduPrintRecordController#analyzeDocument}）
     *     → {@code IEduOcrService#analyzeDocument} / {@code EduOcrServiceImpl#analyzeDocument}
     *     → {@code DocumentPageAnalyzer#analyze} 内部的 {@code analyzePdf}、{@code analyzeDocxXmlParts}、
     *     {@code analyzeDoc}、{@code analyzeXlsx}、{@code analyzeXls}。</li>
     *   <li><b>内部依赖</b>：无。</li>
     *   <li><b>下游交互</b>：无数据库表或外部接口交互。</li>
     *   <li><b>返回流向</b>：无返回值；写入的值随后通过 {@link #getPageCount()} 输出至前端响应。</li>
     * </ul>
     *
     * @param pageCount 文档原始页数（通常为大于 0 的整数，Excel 为 sheet 数；无法识别时可传 {@code null}）
     */
    public void setPageCount(Integer pageCount)
    {
        this.pageCount = pageCount;
    }

    /**
     * 获取检测到的文档源纸张规格。
     *
     * <p><b>业务步骤</b>：直接返回当前实例保存的 {@link #sourcePaperType} 字段值。
     * <p><b>事务 / 权限 / 参数校验</b>：无事务；无权限校验注解；无入参。
     * <p><b>边界与异常处理</b>：不抛出异常；对于 Excel 文件、无法匹配容差尺寸的 PDF 或解析失败场景返回 {@code null}。
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方</b>：
     *     {@code POST /edu/record/analyze-document}（{@code EduPrintRecordController#analyzeDocument}）响应的
     *     Jackson 序列化过程；单元测试 {@code DocumentPageAnalyzerTest} 中对纸型识别结果的断言。</li>
     *   <li><b>内部依赖</b>：无。</li>
     *   <li><b>下游交互</b>：无数据库表或外部接口交互。</li>
     *   <li><b>返回流向</b>：序列化为 JSON 字段 {@code data.sourcePaperType} 传递到前端，参与纸型默认选择及 8K 等折算逻辑。</li>
     * </ul>
     *
     * @return 归一化后的源纸张规格编码（{@code "A4"}/{@code "A3"}/{@code "8K"}/{@code "16K"}），未检测到时返回 {@code null}
     */
    public String getSourcePaperType()
    {
        return sourcePaperType;
    }

    /**
     * 设置检测到的文档源纸张规格。
     *
     * <p><b>业务步骤</b>：将页面尺寸识别器输出的纸张规格字符串写入 {@link #sourcePaperType} 字段。
     * <p><b>事务 / 权限 / 参数校验</b>：无事务；无权限校验注解；不校验枚举合法性，由 {@code DocumentPageAnalyzer} 统一归一化。
     * <p><b>边界与异常处理</b>：不抛出异常；允许传入 {@code null} 表示未识别出标准纸张规格。
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方</b>：
     *     {@code POST /edu/record/analyze-document}（{@code EduPrintRecordController#analyzeDocument}）
     *     → {@code IEduOcrService#analyzeDocument} / {@code EduOcrServiceImpl#analyzeDocument}
     *     → {@code DocumentPageAnalyzer#analyze} 内部的 {@code analyzePdf}、{@code analyzeDocxXmlParts}、{@code analyzeDoc}。</li>
     *   <li><b>内部依赖</b>：无。</li>
     *   <li><b>下游交互</b>：无数据库表或外部接口交互。</li>
     *   <li><b>返回流向</b>：无返回值；写入值供上游序列化输出至前端。</li>
     * </ul>
     *
     * @param sourcePaperType 源纸张规格编码（如 {@code "A4"}、{@code "A3"}、{@code "8K"}、{@code "16K"}，无法识别时为 {@code null}）
     */
    public void setSourcePaperType(String sourcePaperType)
    {
        this.sourcePaperType = sourcePaperType;
    }

    /**
     * 获取文档是否成功解析的布尔标识。
     *
     * <p><b>业务步骤</b>：直接返回当前实例的 {@link #parseable} 字段值。
     * <p><b>事务 / 权限 / 参数校验</b>：无事务；无权限校验注解；无入参。
     * <p><b>边界与异常处理</b>：不抛出异常；字段默认值为 {@code Boolean.FALSE}，但若外部显式调用
     * {@link #setParseable(Boolean)} 传入 {@code null}，则可能返回 {@code null}，调用方宜使用
     * {@code Boolean.TRUE.equals(res.getParseable())} 做空安全判断。
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方</b>：
     *     {@code POST /edu/record/analyze-document}（{@code EduPrintRecordController#analyzeDocument}）的 JSON 序列化器；
     *     单元测试 {@code DocumentPageAnalyzerTest} 中对解析成功状态的校验。</li>
     *   <li><b>内部依赖</b>：无。</li>
     *   <li><b>下游交互</b>：无数据库表或外部接口交互。</li>
     *   <li><b>返回流向</b>：序列化为 JSON 字段 {@code data.parseable} 返回前端，决定前端是否自动回填页数/纸型或仅展示失败提示。</li>
     * </ul>
     *
     * @return 解析状态标识：{@code true} 表示成功解析，{@code false} 表示解析失败或不支持该文件格式
     */
    public Boolean getParseable()
    {
        return parseable;
    }

    /**
     * 设置文档是否成功解析的布尔标识。
     *
     * <p><b>业务步骤</b>：更新当前实例的 {@link #parseable} 字段。
     * <p><b>事务 / 权限 / 参数校验</b>：无事务；无权限校验注解；不做非空强制校验。
     * <p><b>边界与异常处理</b>：不抛出异常；调用方应避免传入 {@code null}，建议仅传入 {@code Boolean.TRUE} 或 {@code Boolean.FALSE}。
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方</b>：
     *     本类静态工厂 {@link #fail(String)}；以及请求链路
     *     {@code POST /edu/record/analyze-document}（{@code EduPrintRecordController#analyzeDocument}）
     *     → {@code EduOcrServiceImpl#analyzeDocument}
     *     → {@code DocumentPageAnalyzer#analyze} 内部的 {@code analyzePdf}、{@code analyzeDocxXmlParts}、
     *     {@code analyzeDoc}、{@code analyzeXlsx}、{@code analyzeXls}。</li>
     *   <li><b>内部依赖</b>：无。</li>
     *   <li><b>下游交互</b>：无数据库表或外部接口交互。</li>
     *   <li><b>返回流向</b>：无返回值；状态值随后用于前端判断是否采用解析结果。</li>
     * </ul>
     *
     * @param parseable 是否成功解析（{@code true} 表示解析成功，{@code false} 表示失败）
     */
    public void setParseable(Boolean parseable)
    {
        this.parseable = parseable;
    }

    /**
     * 获取解析结果的提示信息或失败错误消息。
     *
     * <p><b>业务步骤</b>：直接返回当前实例的 {@link #msg} 字段值。
     * <p><b>事务 / 权限 / 参数校验</b>：无事务；无权限校验注解；无入参。
     * <p><b>边界与异常处理</b>：不抛出异常；未赋值时返回 {@code null}。
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方</b>：
     *     {@code POST /edu/record/analyze-document}（{@code EduPrintRecordController#analyzeDocument}）响应的
     *     Jackson 序列化过程。</li>
     *   <li><b>内部依赖</b>：无。</li>
     *   <li><b>下游交互</b>：无数据库表或外部接口交互。</li>
     *   <li><b>返回流向</b>：序列化为 JSON 字段 {@code data.msg} 返回前端，用于向文印登记操作员展示识别说明、估算核对警告或错误原因。</li>
     * </ul>
     *
     * @return 解析提示信息或失败原因文本；未设置时返回 {@code null}
     */
    public String getMsg()
    {
        return msg;
    }

    /**
     * 设置解析结果的提示信息或失败错误消息。
     *
     * <p><b>业务步骤</b>：将面向用户的提示文案或异常原因写入当前实例的 {@link #msg} 字段。
     * <p><b>事务 / 权限 / 参数校验</b>：无事务；无权限校验注解；不做长度或非空校验。
     * <p><b>边界与异常处理</b>：不抛出异常；允许传入 {@code null} 或空字符串，但业务上建议始终提供可读的中文提示。
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方</b>：
     *     本类静态工厂 {@link #fail(String)}；以及请求链路
     *     {@code POST /edu/record/analyze-document}（{@code EduPrintRecordController#analyzeDocument}）
     *     → {@code EduOcrServiceImpl#analyzeDocument}
     *     → {@code DocumentPageAnalyzer#analyze} 内部的 {@code analyzePdf}、{@code analyzeDocxXmlParts}、
     *     {@code analyzeDoc}、{@code analyzeXlsx}、{@code analyzeXls}。</li>
     *   <li><b>内部依赖</b>：无。</li>
     *   <li><b>下游交互</b>：无数据库表或外部接口交互。</li>
     *   <li><b>返回流向</b>：无返回值；文本内容最终序列化输出给前端页面提示用户。</li>
     * </ul>
     *
     * @param msg 面向前端展示的提示信息或错误说明文本
     */
    public void setMsg(String msg)
    {
        this.msg = msg;
    }

    /**
     * 便捷静态工厂方法：构造表示“文档解析失败”的结果对象。
     *
     * <p><b>核心业务逻辑步骤</b>：
     * <ol>
     *   <li>创建新的 {@link DocumentAnalysisResult} 实例，此时 {@code pageCount} 与 {@code sourcePaperType} 保持默认 {@code null}。</li>
     *   <li>显式将 {@code parseable} 置为 {@code false}，明确传达失败语义。</li>
     *   <li>写入失败原因文案 {@code msg} 并返回该实例。</li>
     * </ol>
     * <p><b>事务 / 权限 / 参数校验</b>：无事务；无权限校验注解；不对入参 {@code msg} 做非空校验。
     * <p><b>边界与异常处理</b>：纯内存对象构造，不抛出异常；若传入 {@code msg} 为 {@code null}，返回的 DTO 中
     * {@code msg} 为 {@code null}、{@code parseable} 为 {@code false}、{@code pageCount} 与 {@code sourcePaperType} 为 {@code null}；
     * 每次调用均返回独立新实例，无共享状态，天然线程安全。
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方</b>：
     *     {@code POST /edu/record/analyze-document}（{@code EduPrintRecordController#analyzeDocument}）
     *     → {@code IEduOcrService#analyzeDocument} / {@code EduOcrServiceImpl#analyzeDocument}
     *     → {@code DocumentPageAnalyzer#analyze(MultipartFile)}（文件为空、扩展名不支持、捕获解析异常分支）
     *     及 {@code DocumentPageAnalyzer#analyzeDoc(byte[])}（无法识别老版 {@code .doc} 页数兜底分支）。</li>
     *   <li><b>内部依赖</b>：调用本类 {@link #setParseable(Boolean)} 与 {@link #setMsg(String)}。</li>
     *   <li><b>下游交互</b>：无数据库表或外部接口交互。</li>
     *   <li><b>返回流向</b>：逐层返回至 {@code EduPrintRecordController#analyzeDocument} 并封装在 {@code AjaxResult.success(...)}
     *       中返回前端，前端据此提示操作员手动填写页数或检查原稿文件（HTTP 与接口本身仍返回成功态，避免中断登记表单流程）。</li>
     * </ul>
     *
     * @param msg 失败原因说明（如 {@code "文件为空"}、{@code "不支持的文件格式：..."}、{@code "解析失败：..."} 等）
     * @return 封装了失败状态（{@code parseable=false}、{@code pageCount=null}、{@code sourcePaperType=null}）的解析结果对象
     */
    public static DocumentAnalysisResult fail(String msg)
    {
        // 保持 pageCount 与 sourcePaperType 默认为 null，避免前端将失败结果误当作有效页数或纸型回填
        DocumentAnalysisResult r = new DocumentAnalysisResult();
        // 显式重设 false 以强化工厂方法的失败语义，避免受未来字段默认值变更影响
        r.setParseable(false);
        r.setMsg(msg);
        return r;
    }
}