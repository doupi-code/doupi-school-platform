package com.doupi.edu.service.impl;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Semaphore;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import com.benjaminwan.ocrlibrary.OcrResult;
import com.doupi.common.utils.StringUtils;
import com.doupi.edu.domain.EduClass;
import com.doupi.edu.domain.EduTeacher;
import com.doupi.edu.domain.dto.DocumentAnalysisResult;
import com.doupi.edu.domain.dto.EduPrintOcrResult;
import com.doupi.edu.mapper.EduClassMapper;
import com.doupi.edu.mapper.EduTeacherMapper;
import com.doupi.edu.service.IEduOcrService;
import com.doupi.edu.util.DocumentPageAnalyzer;
import com.doupi.edu.service.impl.ocr.ChatLayoutSegmenter;
import com.doupi.edu.service.impl.ocr.ChatTopologyParser;
import com.doupi.edu.service.impl.ocr.EduPrintIntentExtractor;
import com.doupi.stock.domain.StockGoods;
import com.doupi.stock.mapper.StockGoodsMapper;
import io.github.mymonstercat.Model;
import io.github.mymonstercat.ocr.InferenceEngine;
import io.github.mymonstercat.ocr.config.HardwareConfig;

/**
 * 本地离线高精度 OCR 及微信截图/聊天文本/导出目录信息提取服务实现类
 * <p>
 * 所属模块：doupi-edu（教务管理 - 文印登记与智能预填子模块）<br>
 * 所属分层：ServiceImpl（业务服务实现层，实现 {@link IEduOcrService} 接口）
 * </p>
 *
 * <h3>核心职责与整体功能定位</h3>
 * <ul>
 *   <li><b>微信截图离线 OCR 解析</b>：基于本地 RapidOCR / PaddleOCR ONNX 推理引擎执行纯 CPU 文本检测与识别，结合自适应版面切分、对话拓扑建模、消息归一化与确定性意图绑定，将微信聊天截图转化为结构化文印预填任务队列；</li>
 *   <li><b>纯文本聊天记录提取</b>：支持直接粘贴微信对话文本，跳过图像 OCR 阶段直达规则解析、教师档案匹配与历史登记核重；</li>
 *   <li><b>微信导出目录结构化解析</b>：对多会话、多天、多附件的微信导出目录消息进行会话隔离解析，保留来源会话/消息 ID 及导出附件路径；</li>
 *   <li><b>文档页数与纸张规格分析</b>：解析 PDF/Word/Excel 原稿文件的真实页数与源纸张规格，供前端自动换算耗纸总数；</li>
 *   <li><b>档案回填与历史查重排优</b>：结合校内教师库自动预填唯一匹配教师及其年级学科，并在不自动跳过的前提下按来源消息 ID 与材料名称核对历史印刷登记，复用已有原稿附件并定位首个未登记候选任务。</li>
 * </ul>
 *
 * <h3>依赖的核心组件 / 工具 / 第三方库</h3>
 * <ul>
 *   <li><b>OCR 推理与图像处理</b>：RapidOCR ONNX（{@code io.github.mymonstercat.ocr.InferenceEngine}、{@code Model.ONNX_PPOCR_V3}、{@code HardwareConfig}）、{@code com.benjaminwan.ocrlibrary.OcrResult}、JDK {@link javax.imageio.ImageIO} / {@link java.awt.image.BufferedImage}；</li>
 *   <li><b>对话版面与意图解析管线</b>：{@link ChatLayoutSegmenter}（版面切分）、{@link ChatTopologyParser}（对话气泡拓扑与发送方/操作员角色分离）、{@code ChatMessageNormalizer}（消息归一化）、{@code ChatPrefillParser}（确定性槽位绑定与证据抽取）、{@code WechatExportStructuredParser}（微信导出目录解析）；注：{@link EduPrintIntentExtractor} 保留于导入列表用于历史兼容，当前主流程由 {@code ChatPrefillParser} 承接；</li>
 *   <li><b>文档解析工具</b>：{@link DocumentPageAnalyzer}（基于 PDFBox / Apache POI 解析 PDF、Word、Excel 页数与纸张规格）；</li>
 *   <li><b>数据访问与公共工具</b>：{@link EduTeacherMapper}、{@link StockGoodsMapper}、{@link EduClassMapper}、{@code EduPrintRecordMapper}、{@link StringUtils}、{@code DateUtils}、SLF4J {@link Logger}。</li>
 * </ul>
 *
 * <h3>业务定位与适用场景</h3>
 * 面向校园文印室管理员与教务人员，解决传统“人工翻看微信聊天截图/导出记录 → 手动录入材料名、份数、页数、单双面、纸张规格并核对是否漏印/重印”的效率痛点，提供纯内网离线可用、无外部 API 费用与数据泄露风险的智能预填底座。
 *
 * <h3>【调用总览】</h3>
 * <ul>
 *   <li><b>上游调用方</b>：
 *     <ul>
 *       <li>控制器层：{@code EduPrintRecordController}（通过 {@link IEduOcrService} 接口调用）：
 *         <ul>
 *           <li>{@code POST /edu/record/ocr-parse} → {@link #parseScreenshot(MultipartFile)}</li>
 *           <li>{@code POST /edu/record/text-parse} → {@link #extractInfoFromText(String)}</li>
 *           <li>{@code POST /edu/record/structured-parse} → {@link #parseStructuredMessages(com.doupi.edu.domain.dto.WechatStructuredParseRequest)}</li>
 *           <li>{@code POST /edu/record/analyze-document} → {@link #analyzeDocument(MultipartFile)}</li>
 *         </ul>
 *       </li>
 *       <li>单元测试：{@code OcrParseTest}（直接实例化并反射注入 Mock Mapper，调用 {@code parseScreenshot}、{@code extractInfoFromText} 与静态兼容方法 {@code filterAndAssembleChatText}）、{@code ChatPrefillRegressionTest}（调用 {@code extractInfoFromText}）、{@code EduPrintExtraPaperAndWechatImportTest}（调用 {@code parseStructuredMessages}）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系</b>：
 *     <ul>
 *       <li>本地推理与解析组件：{@code InferenceEngine}（RapidOCR）、{@code DocumentPageAnalyzer}、{@code ChatLayoutSegmenter}、{@code ChatTopologyParser}、{@code ChatMessageNormalizer}、{@code ChatPrefillParser}、{@code WechatExportStructuredParser}；</li>
 *       <li>Mapper 与数据库表：
 *         <ul>
 *           <li>{@link EduTeacherMapper#selectEduTeacherList} → 联表查询 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}（筛选教师/招生教师/行政人员角色）；</li>
 *           <li>{@code EduPrintRecordMapper#selectEduPrintRecordList} → 联表查询 {@code edu_print_record} 及其关联表（{@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}）；</li>
 *           <li>{@link EduClassMapper#selectEduClassList} → 查询 {@code edu_class}（历史预留查询方法 {@code getClasses}）；</li>
 *           <li>{@link StockGoodsMapper#selectEduGoodsList} → 联表查询 {@code edu_goods} 与 {@code edu_supplier}（历史预留查询方法 {@code getPaperGoods}）。</li>
 *         </ul>
 *       </li>
 *     </ul>
 *   </li>
 * </ul>
 */
@Service
public class EduOcrServiceImpl implements IEduOcrService 
{
    /** SLF4J 日志记录器，用于输出 OCR 推理耗时节点、拓扑解析统计及非致命查询降级告警 */
    private static final Logger log = LoggerFactory.getLogger(EduOcrServiceImpl.class);

    /**
     * RapidOCR ONNX 硬件推理配置单实例：
     * 纯 CPU 推理并限制最大线程数为可用核数（上限 2 核），避免高并发图片识别抢占 Tomcat Web 请求处理线程。
     */
    private static final HardwareConfig OCR_HARDWARE_CONFIG;

    /**
     * 本地 OCR 并发保护信号量：
     * 最多允许 2 个并发截图识别请求同时进入 ONNX 引擎；超出的请求在此阻塞排队，防止内存激增或 CPU 打满。
     */
    private static final Semaphore OCR_SEMAPHORE = new Semaphore(2);

    // 类加载时初始化 ONNX 硬件配置，避免每次识别重复构造配置对象
    static 
    {
        HardwareConfig config = HardwareConfig.getOnnxConfig();
        // 至少保留 1 核、最多使用 2 核，兼顾单核容器兼容性与多核服务器上的 Web 响应稳定性
        int cores = Math.max(1, Math.min(2, Runtime.getRuntime().availableProcessors()));
        config.setNumThread(cores);
        config.setGpuIndex(-1); // 显式指定 -1 强制走纯 CPU 推理，避免无 GPU 环境下尝试初始化 CUDA/DirectML 报错
        OCR_HARDWARE_CONFIG = config;
    }

    /** 教师档案 Mapper（必选注入，查询 sys_user 等表获取教师姓名、年级与学科用于自动匹配） */
    @Autowired
    private EduTeacherMapper eduTeacherMapper;

    /** 库存物品 Mapper（可选注入，便于轻量级单测在不挂载库存模块时正常实例化本服务） */
    @Autowired(required = false)
    private StockGoodsMapper stockGoodsMapper;

    /** 班级档案 Mapper（可选注入，供历史班级辅助方法使用及兼容早期反射单测注入） */
    @Autowired(required = false)
    private EduClassMapper eduClassMapper;

    /** 印刷登记 Mapper（可选注入，用于微信来源消息判重、历史同名材料提示及原稿附件秒传复用） */
    @Autowired(required = false)
    private com.doupi.edu.mapper.EduPrintRecordMapper eduPrintRecordMapper;

    /**
     * 解析上传文档文件（PDF / Word / Excel）的页数与源纸张规格，用于文印登记自动换算耗纸数
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>直接将上传的 {@link MultipartFile} 委托给静态分析工具 {@link DocumentPageAnalyzer#analyze(MultipartFile)}；</li>
     *   <li>工具类按文件扩展名与魔数分发至 PDFBox / Apache POI 解析页数（Excel 按 Sheet 数）与首页版面尺寸，并按容差换算为 A4/A3/8K/16K 规格。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（纯流式内存解析，无数据库读写）；</li>
     *   <li>权限校验：本方法无安全注解，由上游 {@code EduPrintRecordController#analyzeDocument} 校验 {@code edu:record:add} 权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；空文件、格式不支持、加密或损坏文件由 {@code DocumentPageAnalyzer#analyze} 内部捕获并兜底返回 {@code parseable = false} 的失败描述对象，不向上抛受检异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/analyze-document} → {@code EduPrintRecordController#analyzeDocument(MultipartFile)} → {@link IEduOcrService#analyzeDocument(MultipartFile)}；</li>
     *   <li>内部依赖：{@link DocumentPageAnalyzer#analyze(MultipartFile)}；</li>
     *   <li>下游交互：无数据库表与外部网络接口交互（仅调用本地 PDFBox / Apache POI 库读取文档字节流）；</li>
     *   <li>返回流向：返回 {@link DocumentAnalysisResult} 至 Controller 封装为 {@code AjaxResult}，供前端文印登记表单自动回填“每份页数”和“纸张类型”。</li>
     * </ul>
     *
     * @param file 上传的待分析原稿文档文件，允许传入空值或不支持格式（底层返回不可解析标志与原因文案）
     * @return {@link DocumentAnalysisResult} 文档解析结果（含 {@code parseable}、{@code pageCount}、{@code sourcePaperType}、{@code msg} 等字段）；空文件或异常文件时返回 {@code parseable = false}
     */
    @Override
    public DocumentAnalysisResult analyzeDocument(MultipartFile file)
    {
        return DocumentPageAnalyzer.analyze(file);
    }

    /**
     * 基于本地离线 RapidOCR（PaddleOCR V3 ONNX）与对话拓扑解析微信聊天截图，提取结构化文印预填任务
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li><b>空文件校验</b>：若 {@code file} 为 {@code null} 或空文件，直接返回 {@code success = false} 的错误结果；</li>
     *   <li><b>临时文件落地</b>：保留原始后缀名（缺省 {@code .png}）在系统临时目录创建 {@code ocr_temp_*} 文件并按 8KB 缓冲流式写入，供底层 C++/JNI ONNX 引擎通过本地文件路径读取；</li>
     *   <li><b>并发限流与 OCR 推理</b>：通过 {@link #OCR_SEMAPHORE} 获取许可（最多 2 路并发）后获取 {@code Model.ONNX_PPOCR_V3} 推理引擎单实例执行识别，同时读取图片像素宽高；</li>
     *   <li><b>版面与对话拓扑建模</b>：依次调用 {@link ChatLayoutSegmenter#segment} 切分顶部导航/侧边栏/正文区，再调用 {@link ChatTopologyParser#parse} 按气泡左右分栏分离发送方与操作员消息并还原纯净聊天文本；</li>
     *   <li><b>消息归一化与槽位抽取</b>：调用 {@code ChatMessageNormalizer#normalize} 转为标准 {@code SourceMessage}，将拓扑识别为操作员自己发送的消息标记为 {@code "operator"}（避免操作员回复干扰任务识别），再调用 {@code ChatPrefillParser#parse} 提取材料名、份数、页数、纸张与单双面；</li>
     *   <li><b>历史核重排优</b>：调用 {@link #checkExistingRecordsAndArrangeQueue(EduPrintOcrResult)} 核对历史同名记录并设置首个未登记索引；</li>
     *   <li><b>资源清理</b>：在嵌套 {@code finally} 中确保释放信号量及删除临时图片文件。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（纯计算推理与只读查重）；</li>
     *   <li>权限校验：本方法无安全注解，由上游 {@code EduPrintRecordController#ocrParse} 校验 {@code edu:record:add} 权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}，通过 {@code file == null || file.isEmpty()} 手动防御。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>方法内部捕获 {@link Throwable}（不仅限于 {@code Exception}，同时兜底本地 ONNX 动态库加载失败等 {@link Error} 或中断异常），记录错误日志并将 {@code result.success} 置为 {@code false}、写入可读错误信息后返回，不向前端抛出 500 异常；</li>
     *   <li>图片宽高读取失败（如特殊编码图片 {@code ImageIO.read} 返回 {@code null} 或抛异常）时静默降级为 {@code 0x0}，由版面切分器自动按 OCR 文本框坐标推算边界；</li>
     *   <li>临时文件无论成功或异常都在外层 {@code finally} 块强制清理，防止磁盘空间泄漏。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/ocr-parse} → {@code EduPrintRecordController#ocrParse(MultipartFile)} → {@link IEduOcrService#parseScreenshot(MultipartFile)}；单元测试 {@code OcrParseTest}；</li>
     *   <li>内部依赖：本地组件 {@code InferenceEngine}、{@link ChatLayoutSegmenter#segment}、{@link ChatTopologyParser#parse}、{@code ChatMessageNormalizer#normalize}、{@code ChatPrefillParser#parse} 以及本类 {@link #checkExistingRecordsAndArrangeQueue(EduPrintOcrResult)}；</li>
     *   <li>下游交互：间接通过 {@code checkExistingRecordsAndArrangeQueue} 调用 {@code EduPrintRecordMapper#selectEduPrintRecordList} → 查询 {@code edu_print_record} 及其关联表；无外部第三方 HTTP 服务调用（纯本地 ONNX 模型推理）；</li>
     *   <li>返回流向：返回 {@link EduPrintOcrResult} 至 Controller 封装为 {@code AjaxResult}，供前端渲染结构化预填表单、聊天证据及疑似重复提示。</li>
     * </ul>
     *
     * @param file 上传的微信聊天截图图片文件（通常为 png/jpg），允许为空（返回失败标识）
     * @return {@link EduPrintOcrResult} 结构化识别结果；成功时含 {@code taskList}、{@code messages}、{@code rawText} 及查重提示；空文件或识别异常时 {@code success = false} 且 {@code msg} 携带失败原因
     */
    @Override
    public EduPrintOcrResult parseScreenshot(MultipartFile file) 
    {
        EduPrintOcrResult result = new EduPrintOcrResult();
        if (file == null || file.isEmpty()) 
        {
            result.setSuccess(false);
            result.setMsg("上传的文件为空！");
            return result;
        }

        File tempFile = null;
        try 
        {
            // 保留原始扩展名，便于 ImageIO 与 RapidOCR 按格式正确解码图片
            String originalFilename = file.getOriginalFilename();
            String suffix = ".png";
            if (originalFilename != null && originalFilename.lastIndexOf('.') > 0) 
            {
                suffix = originalFilename.substring(originalFilename.lastIndexOf('.'));
            }
            // RapidOCR 本地推理引擎仅接受本地磁盘路径，因此需先将上传流落盘为临时文件
            tempFile = File.createTempFile("ocr_temp_", suffix);
            try (InputStream in = file.getInputStream(); FileOutputStream out = new FileOutputStream(tempFile)) 
            {
                // 采用 8KB 固定缓冲区拷贝流，兼顾传输效率与内存占用
                byte[] buffer = new byte[8192];
                int len;
                while ((len = in.read(buffer)) != -1) 
                {
                    out.write(buffer, 0, len);
                }
            }

            // 限制同时进入 ONNX 引擎的线程数（最多 2 路），防止并发 OCR 导致服务 OOM 或 CPU 饿死
            OCR_SEMAPHORE.acquire();
            try 
            {
                log.info("开始执行 RapidOCR 本地高精度识别，图片临时路径: {}", tempFile.getAbsolutePath());
                InferenceEngine engine = InferenceEngine.getInstance(Model.ONNX_PPOCR_V3, OCR_HARDWARE_CONFIG);
                OcrResult ocrResult = engine.runOcr(tempFile.getAbsolutePath());

                int imgWidth = 0, imgHeight = 0;
                try 
                {
                    BufferedImage bimg = ImageIO.read(tempFile);
                    if (bimg != null) 
                    {
                        imgWidth = bimg.getWidth();
                        imgHeight = bimg.getHeight();
                    }
                } 
                // 即使 ImageIO 无法读取某些非标图像尺寸，也不阻断流程；传入 0 将由后续切分器基于坐标极值自适应推导
                catch (Exception ignored) {}

                // 1. 自适应版面切分（识别侧边栏/顶栏与聊天主区分割线 splitX）
                ChatLayoutSegmenter.SegmentResult seg = ChatLayoutSegmenter.segment(ocrResult, imgWidth, imgHeight);

                // 2. 对话拓扑建模与角色分离（基于气泡左右位置区分客户消息与操作员回复）
                ChatTopologyParser.ChatDialogContext ctx = ChatTopologyParser.parse(
                    seg.chatBlocks,
                    seg.headerBlock,
                    seg.splitX,
                    imgWidth,
                    imgHeight
                );

                log.info("拓扑解析完成：提取到文档 {} 个，纯净聊天文本:\n{}", ctx.fileList.size(), ctx.cleanChatText);

                // 4. 业务意图与槽位抽取（先归一化消息，再将拓扑识别为操作员的文本标记为 operator 防止其数量/页数词条误绑到任务）
                List<EduPrintOcrResult.SourceMessage> source = com.doupi.edu.service.impl.ocr.ChatMessageNormalizer.normalize(ctx.cleanChatText);
                for (EduPrintOcrResult.SourceMessage m : source) {
                    if (ctx.operatorMessages.stream().anyMatch(op -> op.text.equals(m.getText()))) m.setType("operator");
                }
                result = com.doupi.edu.service.impl.ocr.ChatPrefillParser.parse(ctx.cleanChatText, source);

                // 5. 查询历史同名登记，仅提示用户核对，并定位首个未登记候选任务索引
                checkExistingRecordsAndArrangeQueue(result);
            } 
            finally 
            {
                // 确保即使推理或拓扑解析中途抛错也必定归还并发许可，防止信号量永久耗尽
                OCR_SEMAPHORE.release();
            }
        } 
        catch (Throwable e) 
        {
            // 捕获 Throwable 以兜底本地 ONNX Runtime JNI/Native 链接错误（Error 级），避免未捕获异常击穿请求
            log.error("RapidOCR 本地高精度识别发生异常", e);
            result.setSuccess(false);
            result.setMsg("本地OCR识别失败: " + e.getMessage());
        } 
        finally 
        {
            // 无论识别成功与否均删除临时图片文件，防止服务器磁盘空间泄漏
            if (tempFile != null && tempFile.exists()) 
            {
                tempFile.delete();
            }
        }
        return result;
    }

    /**
     * 从直接粘贴或 OCR 已还原的纯微信聊天文本中结构化提取文印任务，并自动匹配教师与核对历史记录
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@code ChatPrefillParser#parse(String)} 将原始文本归一化为 {@code SourceMessage} 并执行确定性文印意图与槽位提取；</li>
     *   <li>调用 {@link #matchTeachersForTasks(EduPrintOcrResult)} 按消息发送人或会话名唯一匹配系统教师档案并回填教师 ID、姓名及缺省年级/学科；</li>
     *   <li>调用 {@link #checkExistingRecordsAndArrangeQueue(EduPrintOcrResult)} 检查历史同名登记以标记疑似重复与复用历史附件，并计算首个未登记任务索引。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（纯规则解析与只读查询）；</li>
     *   <li>权限校验：本方法无安全注解，由上游 {@code EduPrintRecordController#textParse} 校验 {@code edu:record:add} 权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；{@code text} 为 {@code null} 或空白串时由 {@code ChatPrefillParser} 容错返回空任务队列，不抛空指针。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/text-parse} → {@code EduPrintRecordController#textParse(java.util.Map)} → {@link IEduOcrService#extractInfoFromText(String)}；单元测试 {@code OcrParseTest}、{@code ChatPrefillRegressionTest}；</li>
     *   <li>内部依赖：{@code ChatPrefillParser#parse(String)} → {@link #matchTeachersForTasks(EduPrintOcrResult)} → {@link #checkExistingRecordsAndArrangeQueue(EduPrintOcrResult)}；</li>
     *   <li>下游交互：调用 {@link EduTeacherMapper#selectEduTeacherList}（查询 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}）与 {@code EduPrintRecordMapper#selectEduPrintRecordList}（查询 {@code edu_print_record} 及其关联表）；</li>
     *   <li>返回流向：返回 {@link EduPrintOcrResult} 至 Controller（Controller 补齐 {@code success = true} 与提示语后返回前端填充任务队列）。</li>
     * </ul>
     *
     * @param text 微信聊天记录纯文本（可包含发送人、时间、文件名及印刷要求，允许为 {@code null} 或空串）
     * @return {@link EduPrintOcrResult}，包含提取的任务列表 {@code taskList}、标准化消息 {@code messages}、匹配到的教师与查重提示信息
     */
    @Override
    public EduPrintOcrResult extractInfoFromText(String text) 
    {
        EduPrintOcrResult result = com.doupi.edu.service.impl.ocr.ChatPrefillParser.parse(text);
        matchTeachersForTasks(result);
        checkExistingRecordsAndArrangeQueue(result);
        return result;
    }

    /**
     * 解析微信导出目录的结构化聊天消息请求（按会话独立解析，保留来源会话 ID、消息 ID 与附件引用）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@code WechatExportStructuredParser#parse(WechatStructuredParseRequest)} 对各会话独立按时间排序与日期过滤，提取带 {@code sourceConversationId}、{@code sourceMessageId} 及 {@code exportMediaUrl} 的待印候选任务；</li>
     *   <li>调用 {@link #matchTeachersForTasks(EduPrintOcrResult)} 按发送人或会话显示名自动唯一匹配校内教师；</li>
     *   <li>调用 {@link #checkExistingRecordsAndArrangeQueue(EduPrintOcrResult)} 基于“来源会话 + 来源消息 ID”精确判定是否已登记（{@code alreadyRegistered = true}），否则进行同会话/跨会话同名材料排查与附件秒传复用，并计算 {@code firstUnregisteredIndex}。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（纯内存结构化解析与只读查询）；</li>
     *   <li>权限校验：本方法无安全注解，由上游 {@code EduPrintRecordController#structuredParse} 校验 {@code edu:record:add} 权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；{@code request} 为 {@code null} 时 {@code WechatExportStructuredParser#parse} 返回 {@code success = false} 及空集合，后续两个内部方法均做空任务防御直接返回。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/structured-parse} → {@code EduPrintRecordController#structuredParse} → {@link IEduOcrService#parseStructuredMessages}；单元测试 {@code EduPrintExtraPaperAndWechatImportTest}；</li>
     *   <li>内部依赖：{@code WechatExportStructuredParser#parse} → {@link #matchTeachersForTasks(EduPrintOcrResult)} → {@link #checkExistingRecordsAndArrangeQueue(EduPrintOcrResult)}；</li>
     *   <li>下游交互：调用 {@link EduTeacherMapper#selectEduTeacherList}（查询 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}）与 {@code EduPrintRecordMapper#selectEduPrintRecordList}（查询 {@code edu_print_record} 及其关联表）；</li>
     *   <li>返回流向：返回 {@link EduPrintOcrResult} 至 Controller 包装后发往前端微信导出目录导入向导，驱动队列排序与已登记/重印状态展示。</li>
     * </ul>
     *
     * @param request 微信导出目录结构化聊天解析请求 DTO，包含会话/消息集合及可选日期范围过滤条件，允许为 {@code null}
     * @return {@link EduPrintOcrResult}，成功时携带多会话聚合任务清单、教师预填及已登记状态标记；请求为空时 {@code success = false}
     */
    @Override
    public EduPrintOcrResult parseStructuredMessages(com.doupi.edu.domain.dto.WechatStructuredParseRequest request)
    {
        EduPrintOcrResult result = com.doupi.edu.service.impl.ocr.WechatExportStructuredParser.parse(request);
        matchTeachersForTasks(result);
        checkExistingRecordsAndArrangeQueue(result);
        return result;
    }

    /**
     * 按发送人或会话显示名匹配系统内教师档案，并在唯一命中时自动预填任务关联教师与缺省年级/学科
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若 {@code result} 或其 {@code taskList} 为空，直接短路返回，避免无效数据库查询；</li>
     *   <li>调用 {@link #getTeachers()} 一次性加载全量有效教师档案列表至内存，避免对任务队列循环查库（消除 N+1 查询）；</li>
     *   <li>遍历每个 {@code PrintTaskItem}：若上游已填好 {@code teacherId} 则跳过，否则委托 {@link #findUniqueMatchingTeacher(List, String, String)} 匹配唯一教师；</li>
     *   <li>唯一命中后回填 {@code teacherId}、{@code teacherName} 与 {@code teacherMatched = true}；仅当任务自身尚未识别出 {@code grade} 或 {@code subject} 时，才采用教师档案中的年级/学科兜底补全。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（只读查询与内存对象属性回填）；</li>
     *   <li>权限校验：私有内部方法，无独立权限注解，由外层业务接口鉴权；</li>
     *   <li>参数校验：手工判空 {@code result}、{@code taskList} 与 {@code teachers}，任一为空安全返回。</li>
     * </ul>
     * <p>
     * 边界情况处理：
     * <ul>
     *   <li>教师库为空或查询异常（{@code getTeachers()} 返回空列表）时直接返回，不影响其余解析字段输出；</li>
     *   <li>严格遵循“宁缺毋滥”原则：同名多位教师或未匹配到时保持 {@code teacherId = null}，由前端人工下拉选择，防止张冠李戴；</li>
     *   <li>优先保留任务上下文显式提取出的年级与学科，教师档案属性仅作空白兜底。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #extractInfoFromText(String)}、{@link #parseStructuredMessages(com.doupi.edu.domain.dto.WechatStructuredParseRequest)}；</li>
     *   <li>内部依赖：{@link #getTeachers()} → {@link #findUniqueMatchingTeacher(List, String, String)}；</li>
     *   <li>下游交互：通过 {@link #getTeachers()} 调用 {@link EduTeacherMapper#selectEduTeacherList} → 联表查询 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}；</li>
     *   <li>返回流向：无返回值（直接就地修改 {@code result.getTaskList()} 中各任务的教师及年级/学科字段）。</li>
     * </ul>
     *
     * @param result 解析出的文印预填结果对象（直接就地填充其内部 {@code taskList} 元素；可为 {@code null}）
     */
    private void matchTeachersForTasks(EduPrintOcrResult result)
    {
        if (result == null || result.getTaskList() == null || result.getTaskList().isEmpty())
        {
            return;
        }
        List<EduTeacher> teachers = getTeachers();
        if (teachers == null || teachers.isEmpty())
        {
            return;
        }
        for (EduPrintOcrResult.PrintTaskItem item : result.getTaskList())
        {
            // 若解析阶段已显式绑定过 teacherId，则尊重已有结果不再覆盖
            if (item.getTeacherId() != null)
            {
                continue;
            }
            EduTeacher matched = findUniqueMatchingTeacher(teachers, item.getSender(), item.getSourceConversationName());
            if (matched != null)
            {
                item.setTeacherId(matched.getTeacherId());
                item.setTeacherName(matched.getTeacherName());
                item.setTeacherMatched(true);
                // 仅当聊天文本/文件名未指定年级或学科时，才使用教师默认任教年级/学科兜底
                if (StringUtils.isEmpty(item.getGrade()) && StringUtils.isNotEmpty(matched.getGrade()))
                {
                    item.setGrade(matched.getGrade());
                }
                if (StringUtils.isEmpty(item.getSubject()) && StringUtils.isNotEmpty(matched.getSubject()))
                {
                    item.setSubject(matched.getSubject());
                }
            }
        }
    }

    /**
     * 在给定教师集合中按候选名称依次尝试“精确匹配”与“包含匹配”，仅当命中唯一教师时返回
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>构建按优先级排列的候选名称数组 {@code [sender, convName]}（优先发送人昵称，其次来源会话显示名）；</li>
     *   <li>对每个非空候选名去除首尾空白后执行第一轮精确匹配（{@code clean.equals(teacherName.trim())}），若恰好命中 1 位教师立即返回；</li>
     *   <li>若精确匹配未唯一命中，执行第二轮包含匹配（要求教师姓名长度 &gt;= 2 且 {@code clean.contains(teacherName.trim())}），以兼容微信备注名如“校办-汪思雅”、“高一语文张伟”等场景，仅在恰好命中 1 位时返回；</li>
     *   <li>所有候选均未唯一匹配（0 个或多个重名/歧义命中）时返回 {@code null}。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务/权限/校验注解：无（纯内存流式匹配辅助方法）；</li>
     *   <li>空值与噪声防御：跳过为空的候选名及 {@code teacherName} 为空的档案，限制包含匹配姓名长度不少于 2 字，避免单字名误匹配微信备注前缀。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #matchTeachersForTasks(EduPrintOcrResult)}；</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}、{@link StringUtils#isNotEmpty(String)}；</li>
     *   <li>下游交互：无数据库与外部接口调用（纯内存 {@code List<EduTeacher>} 遍历）；</li>
     *   <li>返回流向：返回唯一命中的 {@link EduTeacher} 实例（未匹配或存在多教师歧义时返回 {@code null}），供 {@code matchTeachersForTasks} 回填任务项。</li>
     * </ul>
     *
     * @param teachers 全量有效教师档案列表（非空，元素允许偶发 {@code null}）
     * @param sender   消息发送人显示名，允许为 {@code null}
     * @param convName 来源微信会话名称/备注名，允许为 {@code null}
     * @return 唯一匹配的 {@link EduTeacher} 对象；无匹配或存在多个候选歧义时返回 {@code null}
     */
    private EduTeacher findUniqueMatchingTeacher(List<EduTeacher> teachers, String sender, String convName)
    {
        // 优先匹配消息发送人（群聊中发送人更准确），其次退化到单聊/导出会话名
        String[] candidates = new String[] { sender, convName };
        for (String raw : candidates)
        {
            if (StringUtils.isEmpty(raw))
            {
                continue;
            }
            String clean = raw.trim();
            // 1. 精确匹配：仅当唯一命中 1 人时直接采纳，同名多人则放弃自动绑定以防误填
            List<EduTeacher> exact = teachers.stream()
                    .filter(t -> t != null && StringUtils.isNotEmpty(t.getTeacherName()) && clean.equals(t.getTeacherName().trim()))
                    .toList();
            if (exact.size() == 1)
            {
                return exact.get(0);
            }
            // 2. 包含匹配（如“校办-汪思雅”匹配“汪思雅”）；限制教师姓名 >= 2 字以规避单字简称误触发
            List<EduTeacher> contained = teachers.stream()
                    .filter(t -> t != null && StringUtils.isNotEmpty(t.getTeacherName()) && t.getTeacherName().trim().length() >= 2 && clean.contains(t.getTeacherName().trim()))
                    .toList();
            if (contained.size() == 1)
            {
                return contained.get(0);
            }
        }
        return null;
    }

    /**
     * 核验任务队列的历史登记状态、复用已存原稿附件并定位首个未登记候选任务索引
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li><b>前置初始化与守卫</b>：先将 {@code firstUnregisteredIndex} 置为 {@code 0}；若 {@code eduPrintRecordMapper} 未注入（如部分无库单元测试）或 {@code taskList} 为空则直接返回；</li>
     *   <li><b>按会话批量预拉取</b>：遍历任务队列收集去重后的 {@code sourceConversationId}，按会话一次性拉取该会话下的历史印刷记录存入本地映射 {@code recordsByConv}，避免对同一会话中的多条任务重复查库（消除 N+1）；</li>
     *   <li><b>第一级精确来源判重</b>：若任务携带非空 {@code (sourceConversationId, sourceMessageId)}，在 {@code recordsByConv} 中过滤已作废（{@code status == "2"}）和已逻辑删除（{@code delFlag == "2"}）记录后，调用 {@link #sourceMessageMatches(String, String)} 比对消息 ID；一旦命中，标记 {@code alreadyRegistered = true}、{@code reprintConfirmed = false}、回填 {@code existingPrintId} 与说明文案，并追加复核原因（需人工显式勾选重印方才提交）；</li>
     *   <li><b>第二级同会话同名疑似重复与附件复用</b>：未命中精确来源但材料名 {@code printName} 非空时，优先零开销检索当前会话已缓存记录中的同名有效单据，提示“疑似重复（同联系人已有同名材料）”；若当前任务尚无附件而历史单据已存档原稿附件，直接复用其 {@code attachment}、将 {@code attachmentStatus} 置为 {@code "available"}，并按需补全缺省 {@code pageCount} 与 {@code paperType}；</li>
     *   <li><b>第三级跨会话同名疑似重复排查</b>：同会话未命中时，以 {@code printName}（附加 {@code teacherId} 若已匹配）为条件查询全库并缓存在 {@code historyRecordsByName}；为防止超大型导出目录引发数据库风暴，跨会话不同材料名查库次数上限固定为 100 次；命中严格同名有效单据时同样提示疑似重复并执行原稿附件秒传复用；</li>
     *   <li><b>计算首个未登记索引</b>：顺序扫描 {@code taskList}，找到第一条既未标记 {@code alreadyRegistered = true} 也未标记 {@code skipped = true} 的候选任务索引写入 {@code result.setFirstUnregisteredIndex}（全部已登记/跳过时保持默认 {@code 0}）。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（纯只读核重，不加锁、不写库；真正落库防重锁由提交阶段 {@code EduPrintRecordServiceImpl} 负责）；</li>
     *   <li>权限校验：私有方法，无独立安全注解；</li>
     *   <li>参数校验：假定调用方传入非空 {@code result}；内部对 {@code eduPrintRecordMapper}、{@code taskList}、会话 ID、消息 ID、材料名、附件及打印时间均做了空值防御。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>单次按会话查库或按材料名查库发生异常时捕获 {@link Exception}，仅记录 warn 日志并回退为空列表缓存，不阻断整体解析流程；</li>
     *   <li>由于 MyBatis {@code selectEduPrintRecordList} 对 {@code printName} 采用模糊匹配（{@code LIKE}），因此在 Java 循环内额外校验 {@code item.getPrintName().equals(record.getPrintName())} 以保证精确同名才触发疑似重复提示与附件复用；</li>
     *   <li>作废（{@code "2"}）或已删（{@code "2"}）历史记录不计入重复拦截，确保作废重做场景可顺利重新登记。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #parseScreenshot(MultipartFile)}、{@link #extractInfoFromText(String)}、{@link #parseStructuredMessages(com.doupi.edu.domain.dto.WechatStructuredParseRequest)}；</li>
     *   <li>内部依赖：{@link #sourceMessageMatches(String, String)}、{@code com.doupi.common.utils.DateUtils#parseDateToStr(String, java.util.Date)}、{@link StringUtils}；</li>
     *   <li>下游交互：调用 {@code EduPrintRecordMapper#selectEduPrintRecordList} → 联表查询 {@code edu_print_record}（及关联表 {@code sys_user}、{@code edu_teacher}、{@code edu_class}、{@code edu_goods}、{@code edu_stock_out}）；</li>
     *   <li>返回流向：无返回值，就地更新 {@code result.firstUnregisteredIndex} 及 {@code result.taskList} 中各任务的查重标志、说明、复核原因与复用附件字段。</li>
     * </ul>
     *
     * @param result 已提取出候选任务队列的预填结果对象（不可为 {@code null}）
     */
    private void checkExistingRecordsAndArrangeQueue(EduPrintOcrResult result)
    {
        result.setFirstUnregisteredIndex(0);
        if (eduPrintRecordMapper == null || result.getTaskList() == null || result.getTaskList().isEmpty()) return;

        // 预先按会话ID批量拉取该会话下的已有记录，避免逐条查询引发 N+1 性能问题
        java.util.Map<String, List<com.doupi.edu.domain.EduPrintRecord>> recordsByConv = new java.util.HashMap<>();
        for (EduPrintOcrResult.PrintTaskItem item : result.getTaskList())
        {
            String convId = item.getSourceConversationId();
            if (StringUtils.isNotEmpty(convId) && !recordsByConv.containsKey(convId))
            {
                try
                {
                    com.doupi.edu.domain.EduPrintRecord q = new com.doupi.edu.domain.EduPrintRecord();
                    q.setSourceConversationId(convId);
                    List<com.doupi.edu.domain.EduPrintRecord> list = eduPrintRecordMapper.selectEduPrintRecordList(q);
                    recordsByConv.put(convId, list != null ? list : Collections.emptyList());
                }
                catch (Exception ex)
                {
                    // 单会话查库失败降级为空集合，避免局部故障中断整批消息解析
                    log.warn("按会话ID查询已有印刷记录失败, sourceConversationId: {}", convId, ex);
                    recordsByConv.put(convId, Collections.emptyList());
                }
            }
        }

        // 跨会话按材料名称查询的本地请求级缓存，避免同批任务内重复材料名多次查库
        java.util.Map<String, List<com.doupi.edu.domain.EduPrintRecord>> historyRecordsByName = new java.util.HashMap<>();

        for (EduPrintOcrResult.PrintTaskItem item : result.getTaskList())
        {
            boolean matchedBySource = false;
            String convId = item.getSourceConversationId();
            String msgId = item.getSourceMessageId();
            // 优先做来源会话+消息 ID 的精确判重（仅针对带结构化来源标识的导出目录任务）
            if (StringUtils.isNotEmpty(convId) && StringUtils.isNotEmpty(msgId))
            {
                List<com.doupi.edu.domain.EduPrintRecord> convRecords = recordsByConv.getOrDefault(convId, Collections.emptyList());
                for (com.doupi.edu.domain.EduPrintRecord record : convRecords)
                {
                    // "2" 在状态中代表已作废，在 del_flag 中代表已逻辑删除；此类无效记录不应阻断重新登记
                    if ("2".equals(record.getStatus()) || "2".equals(record.getDelFlag()))
                    {
                        continue;
                    }
                    if (sourceMessageMatches(msgId, record.getSourceMessageId()))
                    {
                        item.setAlreadyRegistered(true);
                        // 默认置 false，要求前端用户必须显式勾选“重印”才允许再次提交
                        item.setReprintConfirmed(false);
                        item.setExistingPrintId(record.getPrintId());
                        String time = record.getPrintTime() == null ? "时间未知" :
                                com.doupi.common.utils.DateUtils.parseDateToStr("yyyy-MM-dd", record.getPrintTime());
                        item.setExistingRecordDesc("已登记（来源会话与消息匹配）：单据 #" + record.getPrintId() + "，" + time);
                        if (!item.getReviewReasons().contains("该聊天消息已登记，如需再次提交请选择重印"))
                        {
                            item.getReviewReasons().add("该聊天消息已登记，如需再次提交请选择重印");
                        }
                        matchedBySource = true;
                        break;
                    }
                }
            }

            // 已由精确来源匹配锁定，或材料名为空无法进行同名对比时，跳过后续同名查重
            if (matchedBySource || StringUtils.isEmpty(item.getPrintName())) continue;

            // 1. 优先在当前会话已拉取记录中零开销匹配（无需任何数据库查询）
            boolean matchedSameConv = false;
            List<com.doupi.edu.domain.EduPrintRecord> convRecords = recordsByConv.getOrDefault(convId, Collections.emptyList());
            for (com.doupi.edu.domain.EduPrintRecord record : convRecords)
            {
                // 跳过材料名不严格相等、已作废（status='2'）或已删除（delFlag='2'）的历史单据
                if (!item.getPrintName().equals(record.getPrintName()) || "2".equals(record.getStatus()) || "2".equals(record.getDelFlag())) continue;
                item.setExistingPrintId(record.getPrintId());
                String time = record.getPrintTime() == null ? "时间未知" :
                    com.doupi.common.utils.DateUtils.parseDateToStr("yyyy-MM-dd", record.getPrintTime());
                item.setExistingRecordDesc("疑似重复（同联系人已有同名材料）：单据 #" + record.getPrintId() + "，" + time);
                item.getReviewReasons().add("疑似已有同名登记，请确认不是重复登记");
                // 同文件复用秒传链接：如果当前任务缺少附件而历史记录已存在原稿附件，直接复用附件链接与规格
                if (StringUtils.isEmpty(item.getAttachment()) && StringUtils.isNotEmpty(record.getAttachment()))
                {
                    item.setAttachment(record.getAttachment());
                    item.setAttachmentStatus("available");
                    // 仅在当前任务未识别出页数/纸张时，继承历史记录中的已确认规格
                    if (item.getPageCount() == null && record.getPageCount() != null)
                    {
                        item.setPageCount(record.getPageCount());
                    }
                    if (StringUtils.isEmpty(item.getPaperType()) && StringUtils.isNotEmpty(record.getPaperType()))
                    {
                        item.setPaperType(record.getPaperType());
                    }
                }
                matchedSameConv = true;
                break;
            }
            if (matchedSameConv) continue;

            // 2. 跨会话排查：使用本地缓存避免重复查询同一材料名，并限制单次解析的最大查询频次
            String printName = item.getPrintName();
            if (!historyRecordsByName.containsKey(printName))
            {
                // 魔法值 100：单次请求最多触发 100 次跨会话查库，防止海量微信导出消息拖垮数据库
                if (historyRecordsByName.size() < 100)
                {
                    try
                    {
                        com.doupi.edu.domain.EduPrintRecord query = new com.doupi.edu.domain.EduPrintRecord();
                        query.setPrintName(printName);
                        // 若已精确识别出教师，则缩小至该教师维度查重以减少无关同名噪声
                        if (item.getTeacherId() != null) query.setTeacherId(item.getTeacherId());
                        List<com.doupi.edu.domain.EduPrintRecord> records = eduPrintRecordMapper.selectEduPrintRecordList(query);
                        historyRecordsByName.put(printName, records != null ? records : Collections.emptyList());
                    }
                    catch (Exception ex)
                    {
                        log.warn("查询已有印刷记录失败, printName: {}", printName, ex);
                        historyRecordsByName.put(printName, Collections.emptyList());
                    }
                }
                else
                {
                    // 超出单次查询限额后写入空集合占位，防止后续相同材料名继续穿透
                    historyRecordsByName.put(printName, Collections.emptyList());
                }
            }

            List<com.doupi.edu.domain.EduPrintRecord> records = historyRecordsByName.getOrDefault(printName, Collections.emptyList());
            for (com.doupi.edu.domain.EduPrintRecord record : records)
            {
                // Mapper 层对 printName 使用 LIKE 模糊查询，此处必须二次 equals 精确比对防止子串误判
                if (!item.getPrintName().equals(record.getPrintName()) || "2".equals(record.getStatus()) || "2".equals(record.getDelFlag())) continue;
                item.setExistingPrintId(record.getPrintId());
                String time = record.getPrintTime() == null ? "时间未知" :
                    com.doupi.common.utils.DateUtils.parseDateToStr("yyyy-MM-dd", record.getPrintTime());
                item.setExistingRecordDesc("疑似重复（材料名称匹配）：单据 #" + record.getPrintId() + "，" + time);
                item.getReviewReasons().add("疑似已有同名登记，请确认不是重复登记");
                // 同文件复用秒传链接：如果当前任务缺少附件而历史记录已存在原稿附件，直接复用附件链接与规格
                if (StringUtils.isEmpty(item.getAttachment()) && StringUtils.isNotEmpty(record.getAttachment()))
                {
                    item.setAttachment(record.getAttachment());
                    item.setAttachmentStatus("available");
                    if (item.getPageCount() == null && record.getPageCount() != null)
                    {
                        item.setPageCount(record.getPageCount());
                    }
                    if (StringUtils.isEmpty(item.getPaperType()) && StringUtils.isNotEmpty(record.getPaperType()))
                    {
                        item.setPaperType(record.getPaperType());
                    }
                }
                break;
            }
        }

        // 设置首个未登记且未跳过的候选索引，前端打开队列审核抽屉时可直接聚焦到此项
        int firstUnregistered = 0;
        for (int i = 0; i < result.getTaskList().size(); i++)
        {
            EduPrintOcrResult.PrintTaskItem t = result.getTaskList().get(i);
            if (!Boolean.TRUE.equals(t.getAlreadyRegistered()) && !Boolean.TRUE.equals(t.getSkipped()))
            {
                firstUnregistered = i;
                break;
            }
        }
        result.setFirstUnregisteredIndex(firstUnregistered);
    }

    /**
     * 判断候选任务的来源消息 ID 与历史登记记录中的来源消息 ID 是否命中同一条源消息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>若任一消息 ID 为空串或 {@code null}，直接返回 {@code false}；</li>
     *   <li>先做去首尾空白后的整串精确相等比对，命中即返回 {@code true}；</li>
     *   <li>若整串不相等，调用 {@link #splitMessageTokens(String)} 将逗号分隔的合并消息 ID 拆解并剥离 {@code #answer} 后缀后转为令牌集合，只要两个集合存在任意交集即判定为同源命中。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务/权限/校验注解：无（纯字符串令牌集合交集判断辅助方法）；</li>
     *   <li>为何支持逗号拆分与 {@code #answer} 剥离：同一组对话合并成多消息关联或试卷附带参考答案拆分登记（消息 ID 会带 {@code #answer} 标记）时，单条记录可能只存了部分消息 ID 或派生 ID，需按基础消息令牌比对是否已登记。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #checkExistingRecordsAndArrangeQueue(EduPrintOcrResult)}；</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}、{@link #splitMessageTokens(String)}；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回布尔命中结果至 {@code checkExistingRecordsAndArrangeQueue}，决定是否将任务标记为 {@code alreadyRegistered = true}。</li>
     * </ul>
     *
     * @param candidateMsgId 当前解析出的候选任务来源消息 ID（可包含逗号分隔多 ID 或 {@code #answer} 后缀），允许为 {@code null}
     * @param recordedMsgId  历史登记单中存储的来源消息 ID，允许为 {@code null}
     * @return {@code true} 表示来源消息存在精确相等或基础消息令牌交集；{@code false} 表示未匹配或任一入参为空
     */
    private boolean sourceMessageMatches(String candidateMsgId, String recordedMsgId)
    {
        if (StringUtils.isEmpty(candidateMsgId) || StringUtils.isEmpty(recordedMsgId))
        {
            return false;
        }
        // 快速路径：完整字符串一致时无需拆分正则处理
        if (candidateMsgId.trim().equals(recordedMsgId.trim()))
        {
            return true;
        }
        java.util.Set<String> cTokens = splitMessageTokens(candidateMsgId);
        java.util.Set<String> rTokens = splitMessageTokens(recordedMsgId);
        for (String ct : cTokens)
        {
            if (rTokens.contains(ct))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * 将逗号分隔的来源消息 ID 字符串拆解为标准化基础消息令牌集合
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>按英文逗号 {@code ","} 切分原始消息 ID 字符串；</li>
     *   <li>对每个分片去除首尾空白并剥离末尾的 {@code "#answer"} 派生标记（参考答案拆分任务专用后缀）；</li>
     *   <li>过滤空分片后加入 {@link java.util.HashSet} 去重返回。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务/权限/校验注解：无（私有纯字符串处理函数）；</li>
     *   <li>边界说明：调用方 {@link #sourceMessageMatches(String, String)} 已前置判空，假定 {@code raw} 非 {@code null}；若分片全为空白则返回空集合。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #sourceMessageMatches(String, String)}；</li>
     *   <li>内部依赖：JDK {@link String#split(String)}、{@link String#replaceFirst(String, String)}；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回基础消息 ID 集合供 {@code sourceMessageMatches} 求交集。</li>
     * </ul>
     *
     * @param raw 原始来源消息 ID 字符串（非 {@code null}，可为单 ID 或逗号拼接的多 ID）
     * @return 去重且剥离 {@code #answer} 后缀的消息令牌集合 {@link java.util.Set}
     */
    private java.util.Set<String> splitMessageTokens(String raw)
    {
        java.util.Set<String> tokens = new java.util.HashSet<>();
        for (String part : raw.split(","))
        {
            // 剥离试卷参考答案拆分产生的 "#answer" 派生后缀，使同一源消息及其答案子单据能互相识别关联
            String p = part.trim().replaceFirst("#answer$", "");
            if (!p.isEmpty())
            {
                tokens.add(p);
            }
        }
        return tokens;
    }

    /**
     * 从 RapidOCR 原始识别结果中过滤界面噪点并重组纯净聊天文本（静态向下兼容入口）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@link ChatLayoutSegmenter#segment(OcrResult, int, int)} 执行自适应版面切分，分离窗口顶栏、联系人列表与主聊天区域；</li>
     *   <li>调用 {@link ChatTopologyParser#parse} 对主聊天区文本框进行气泡拓扑建模、时间轴识别与发送方/操作员分离，输出纯净文本。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务/权限/校验注解：无（公开静态工具兼容方法）；</li>
     *   <li>适用说明：主流程 {@link #parseScreenshot(MultipartFile)} 已直接调用 {@code ChatLayoutSegmenter} 与 {@code ChatTopologyParser} 以获取 {@code operatorMessages} 上下文；保留本静态方法专为旧版调用方与单元测试 {@code OcrParseTest} 维持二进制与源码兼容。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：单元测试 {@code OcrParseTest}（直接调用 {@code EduOcrServiceImpl.filterAndAssembleChatText} 验证版面过滤与对话重组）；</li>
     *   <li>内部依赖：{@link ChatLayoutSegmenter#segment(OcrResult, int, int)} → {@link ChatTopologyParser#parse}；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回过滤界面噪点并按说话人/时间结构化拼接后的纯净聊天字符串 {@code ctx.cleanChatText}。</li>
     * </ul>
     *
     * @param ocrResult RapidOCR 引擎输出的原始识别结果对象（含文本框坐标与识别文字）
     * @param imgWidth  原图宽度（像素）；传入 {@code 0} 时由切分器按坐标极值自动推算
     * @param imgHeight 原图高度（像素）；传入 {@code 0} 时由切分器按坐标极值自动推算
     * @return 清洗并拓扑重组后的纯净聊天文本字符串
     */
    public static String filterAndAssembleChatText(OcrResult ocrResult, int imgWidth, int imgHeight) 
    {
        ChatLayoutSegmenter.SegmentResult seg = ChatLayoutSegmenter.segment(ocrResult, imgWidth, imgHeight);
        ChatTopologyParser.ChatDialogContext ctx = ChatTopologyParser.parse(
            seg.chatBlocks,
            seg.headerBlock,
            seg.splitX,
            imgWidth,
            imgHeight
        );
        return ctx.cleanChatText;
    }

    /**
     * 安全获取系统内所有有效教师档案列表（用于任务发送人自动匹配）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>检查 {@link #eduTeacherMapper} 是否已注入（未注入时跳过查询）；</li>
     *   <li>传入空查询对象调用 {@link EduTeacherMapper#selectEduTeacherList(EduTeacher)} 拉取全部未删除且具备教师/招生/行政角色的账号档案；</li>
     *   <li>捕获一切异常并记录 warn 日志后降级返回空列表，保证核心 OCR/文本解析在数据库短暂异常或无库单测下依然可用。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务/权限/校验注解：无（只读查询与容错降级封装）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #matchTeachersForTasks(EduPrintOcrResult)}；</li>
     *   <li>内部依赖：{@link EduTeacherMapper#selectEduTeacherList(EduTeacher)}；</li>
     *   <li>下游交互：执行 {@code EduTeacherMapper.xml#selectEduTeacherList} → 联表查询 {@code sys_user}、{@code sys_dept}、{@code sys_user_role}、{@code sys_role}；</li>
     *   <li>返回流向：返回 {@link EduTeacher} 列表至 {@code matchTeachersForTasks} 供内存姓名匹配；Mapper 未注入或异常时返回 {@link Collections#emptyList()}。</li>
     * </ul>
     *
     * @return 教师档案列表，查询失败或 Mapper 未注入时返回不可变空列表（永不为 {@code null}，取决于 Mapper 实现，异常时兜底空列表）
     */
    private List<EduTeacher> getTeachers() 
    {
        try 
        {
            if (eduTeacherMapper != null) 
            {
                return eduTeacherMapper.selectEduTeacherList(new EduTeacher());
            }
        } 
        catch (Exception e) 
        {
            // 降级容错：教师匹配属于自动预填增强能力，查库失败不应阻塞主流程返回识别结果
            log.warn("获取教师列表失败: {}", e.getMessage());
        }
        return Collections.emptyList();
    }

    /**
     * 安全获取系统内所有未删除班级档案列表（历史槽位抽取阶段预留辅助方法）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>检查可选依赖 {@link #eduClassMapper} 是否已注入；</li>
     *   <li>调用 {@link EduClassMapper#selectEduClassList(EduClass)} 拉取有效班级列表；</li>
     *   <li>异常时记录 warn 日志并返回空列表兜底。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务/权限/校验注解：无（只读查询封装）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前类内暂无活跃调用方（早期配合 {@code EduPrintIntentExtractor} 使用后保留的私有辅助方法）；</li>
     *   <li>内部依赖：{@link EduClassMapper#selectEduClassList(EduClass)}；</li>
     *   <li>下游交互：执行 {@code EduClassMapper.xml#selectEduClassList} → 查询 {@code edu_class} 表（过滤 {@code del_flag = '0'}）；</li>
     *   <li>返回流向：返回 {@link EduClass} 列表；Mapper 未注入或异常时返回 {@link Collections#emptyList()}。</li>
     * </ul>
     *
     * @return 有效班级档案列表，异常或未注入 Mapper 时返回空列表
     */
    private List<EduClass> getClasses() 
    {
        try 
        {
            if (eduClassMapper != null) 
            {
                return eduClassMapper.selectEduClassList(new EduClass());
            }
        } 
        catch (Exception e) 
        {
            log.warn("获取班级列表失败: {}", e.getMessage());
        }
        return Collections.emptyList();
    }

    /**
     * 安全获取库存中分类为“纸张耗材”的物品列表（历史槽位抽取阶段预留辅助方法）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>检查可选依赖 {@link #stockGoodsMapper} 是否已注入；</li>
     *   <li>构造 {@link StockGoods} 查询条件并设置分类编码 {@code category = "3"}（对应仓储物品字典中的纸张耗材分类）；</li>
     *   <li>调用 {@link StockGoodsMapper#selectEduGoodsList(StockGoods)} 查询有效耗材列表，异常时记录 warn 日志并降级返回空列表。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务/权限/校验注解：无（只读查询封装）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：当前类内暂无活跃调用方（早期配合 {@code EduPrintIntentExtractor} 匹配纸张规格后保留的私有辅助方法）；</li>
     *   <li>内部依赖：{@link StockGoodsMapper#selectEduGoodsList(StockGoods)}；</li>
     *   <li>下游交互：执行 {@code StockGoodsMapper.xml#selectEduGoodsList} → 联表查询 {@code edu_goods} 与 {@code edu_supplier}（过滤 {@code g.del_flag = '0'} 且 {@code g.category = '3'}）；</li>
     *   <li>返回流向：返回纸张耗材 {@link StockGoods} 列表；Mapper 未注入或异常时返回 {@link Collections#emptyList()}。</li>
     * </ul>
     *
     * @return 分类为 {@code "3"}（纸张耗材）的物品列表，异常或未注入 Mapper 时返回空列表
     */
    private List<StockGoods> getPaperGoods() 
    {
        try 
        {
            if (stockGoodsMapper != null) 
            {
                StockGoods query = new StockGoods();
                query.setCategory("3"); // 魔法值 "3"：对应仓储物品分类字典中的“纸张耗材”类别
                return stockGoodsMapper.selectEduGoodsList(query);
            }
        } 
        catch (Exception e) 
        {
            log.warn("获取纸张物品列表失败: {}", e.getMessage());
        }
        return Collections.emptyList();
    }
}
