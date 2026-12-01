package com.doupi.edu.service.impl.ocr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.benjaminwan.ocrlibrary.TextBlock;
import com.doupi.common.utils.StringUtils;

/**
 * 微信 / IM 聊天窗口拓扑与角色建模解析器
 * <p>
 * 所属模块：doupi-edu（教务管理 - 文印登记与智能预填 OCR 子模块）<br>
 * 所属分层：ServiceImpl（业务服务实现层内部的 OCR 对话结构化解析组件，纯静态无状态工具型组件）
 * </p>
 *
 * <h3>核心职责与整体功能定位</h3>
 * <ul>
 *   <li><b>版面时空流重建</b>：接收 {@link ChatLayoutSegmenter} 切分后的主聊天区 {@link TextBlock} 集合，按纵坐标（自上而下）为主、横坐标（同水平行容差内自左向右）为辅恢复聊天消息时间顺序；</li>
 *   <li><b>顶部联系人解析</b>：从独立传入或聊天区顶部的标题块中剥离微信窗口装饰符号，提取联系人姓名/称谓、年级与学科元数据；</li>
 *   <li><b>文件卡片折行拼接</b>：针对微信 PC/手机端长文件名自动换行、文件大小（如 {@code 15.1K}）及客户端角标（如 {@code 微信电脑版}）干扰，按像素间距与左对齐容差还原完整文件名并过滤卡片元数据；</li>
 *   <li><b>气泡左右分栏与角色分离</b>：依据聊天主区宽度 {@code 58%} 分界线及系统时间/撤回正则，将消息精准划分为 {@link MessageRole#TEACHER}（左侧申请教师）、{@link MessageRole#OPERATOR}（右侧绿色气泡操作员自己）与 {@link MessageRole#SYSTEM}（居中系统提示/时间戳），防止操作员回复干扰后续文印意图绑定。</li>
 * </ul>
 *
 * <h3>依赖的核心组件 / 工具 / 第三方库</h3>
 * <ul>
 *   <li><b>OCR 库</b>：{@code com.benjaminwan.ocrlibrary.TextBlock}（RapidOCR 识别的文本框坐标与文字对象）；</li>
 *   <li><b>同包协同组件</b>：{@link ChatLayoutSegmenter#getMinX(TextBlock)}、{@link ChatLayoutSegmenter#getMinY(TextBlock)}（读取文本框包围盒左上角坐标）；</li>
 *   <li><b>公共工具与标准库</b>：{@link StringUtils}、JDK {@link Pattern}/{@link Matcher}、{@link ArrayList}、{@link List}。</li>
 * </ul>
 *
 * <h3>业务定位与适用场景</h3>
 * 处于校园文印智能识别管线（“版面切分 → 拓扑建模 → 消息归一化 → 确定性预填抽取”）的第二环节，专门解决微信聊天截图中多栏混合、气泡无说话人标签、长文件名折行断裂等识别难题，为下游文印任务抽取提供干净且带角色标记的上下文 {@link ChatDialogContext}。
 *
 * <h3>【调用总览】</h3>
 * <ul>
 *   <li><b>上游调用方</b>：
 *     <ul>
 *       <li>{@code POST /edu/record/ocr-parse} → {@code EduPrintRecordController#ocrParse} → {@code EduOcrServiceImpl#parseScreenshot} → {@link #parse(List, TextBlock, int, int, int)}（主流程）；</li>
 *       <li>{@code EduOcrServiceImpl#filterAndAssembleChatText}（静态兼容方法，主要服务于单元测试 {@code OcrParseTest}）→ {@link #parse(List, TextBlock, int, int, int)}；</li>
 *       <li>同包模型与解析器引用：{@link ChatSessionSegmenter}、{@link EduPrintIntentExtractor}、{@link PrintingTurn}、{@link TurnIntentResolver} 引用本类的 {@link ChatDialogContext}、{@link ChatMessage}、{@link MessageRole} 及字典常量 {@link #GRADES}、{@link #SUBJECTS}。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系</b>：
 *     <ul>
 *       <li>内部工具调用：{@link ChatLayoutSegmenter#getMinX(TextBlock)}、{@link ChatLayoutSegmenter#getMinY(TextBlock)}、{@link StringUtils#isEmpty(String)}；</li>
 *       <li>数据访问与外部接口：无 Mapper 注入、无数据库表读写、无外部网络/第三方 API 调用。</li>
 *     </ul>
 *   </li>
 * </ul>
 */
public class ChatTopologyParser 
{
    /** 校园常见中学年级关键字字典（按高中到初中顺序排列，供标题及文本抽取共享复用） */
    public static final String[] GRADES = {"高一", "高二", "高三", "初一", "初二", "初三"};

    /** 校园常规文化课学科关键字字典（供联系人备注解析及下游意图抽取共享复用） */
    public static final String[] SUBJECTS = {"语文", "数学", "英语", "物理", "化学", "生物", "政治", "历史", "地理"};

    /**
     * 聊天消息发送方角色枚举
     * <p>用于区分气泡归属方，防止操作员确认话术或系统时间戳被误识别为教师印刷需求。</p>
     */
    public enum MessageRole 
    {
        /** 左侧申请教师（发送印刷需求文本、待印文件卡片或页数/份数说明） */
        TEACHER,    // 左侧申请教师（发需求、发文件）
        /** 右侧操作员自己（文印室工作人员绿色气泡回复，如“好的”、“打多少份”） */
        OPERATOR,   // 右侧操作员自己（绿色气泡回复：如“好的”、“打多少份”）
        /** 居中时间戳、撤回通知等系统消息 */
        SYSTEM      // 居中时间戳、撤回通知等系统消息
    }

    /**
     * 单条结构化聊天消息模型（封装角色、文件标识、清洗后文本及屏幕定位坐标）
     */
    public static class ChatMessage 
    {
        /** 消息归属角色（教师 / 操作员 / 系统），取值见 {@link MessageRole} */
        public MessageRole role;
        /** 是否为文件卡片消息（{@code true} 表示匹配文档扩展名并已完成折行拼接） */
        public boolean isFile;
        /** 消息清洗后的文本内容（文件消息为完整文件名，如 {@code 高三英语.docx}） */
        public String text;
        /** 消息在原图中的左边界像素横坐标（minX），用于左右气泡分栏判断 */
        public int x;
        /** 消息在原图中的上边界像素纵坐标（minY），用于垂直时间流顺序定位 */
        public int y;
    }

    /**
     * 聊天窗口顶部联系人标题解析结果模型
     */
    public static class HeaderInfo 
    {
        /** 去除窗口前后缀符号后的原始标题文本（如 {@code 普高部-高三-周珲}） */
        public String rawTitle;
        /** 提取到的教师姓名或称谓候选（如 {@code 刘珉}、{@code 徐老师}、{@code 周珲}），无有效值时为 {@code null} */
        public String teacherCandidate; // 提取到的教师候选（如 "刘珉"、"徐老师"、"周珲"）
        /** 从标题中识别出的学科名称（如 {@code 英语}），未识别到时为 {@code null} */
        public String subject;          // 提取到的学科（如 "英语"）
        /** 从标题中识别出的年级名称（如 {@code 高三}），未识别到时为 {@code null} */
        public String grade;            // 提取到的年级（如 "高三"）
    }

    /**
     * 对话拓扑解析完整上下文容器
     * <p>汇聚顶部联系人信息、全部有序消息、按角色拆分的消息集合、提取到的文件列表及纯净文本。</p>
     */
    public static class ChatDialogContext 
    {
        /** 顶部联系人解析元数据（若未传入且首屏未扫描到有效标题，则可能为 {@code null}） */
        public HeaderInfo header;
        /** 左侧教师发送的全部文件名称列表（按对话时间先后顺序排列，非空集合） */
        public List<String> fileList = new ArrayList<>();
        /** 归类为左侧申请教师（{@link MessageRole#TEACHER}）的全部消息集合 */
        public List<ChatMessage> teacherMessages = new ArrayList<>();
        /** 归类为右侧操作员（{@link MessageRole#OPERATOR}）的全部消息集合 */
        public List<ChatMessage> operatorMessages = new ArrayList<>();
        /** 保留完整时间顺序的全部消息集合（包含教师、操作员及系统消息） */
        public List<ChatMessage> allMessages = new ArrayList<>();
        /** 按换行符拼接且剔除文件卡片噪点与顶部标题后的纯净聊天文本 */
        public String cleanChatText = "";
    }

    /**
     * 将版面切分后的主聊天区 {@link TextBlock} 序列构建为带角色区分与完整文件名的对话拓扑模型
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li><b>空输入防御</b>：若 {@code chatBlocks} 为 {@code null} 或空集合，直接返回初始化后的空 {@link ChatDialogContext}；</li>
     *   <li><b>显式标题解析</b>：若上游切分器传入了 {@code headerBlock}，调用 {@link #parseHeaderTitle(String)} 提取联系人、学科与年级；</li>
     *   <li><b>空间坐标时间流排序</b>：复制 {@code chatBlocks} 后按 {@code minY} 升序排列；对于纵坐标差值在 10px 以内的同一视觉行文本块，按 {@code minX} 从左到右次级排序，还原微信自然阅读顺序；</li>
     *   <li><b>左右分栏阈值计算与兜底标题探测</b>：计算主聊天区宽度及 58% 左右气泡分界线 {@code leftRightBoundary}；若 {@code ctx.header} 仍为空，则扫描首屏顶部区域（{@code y <= max(120, imgHeight * 0.12)}）尝试补齐包含教师或学科信息的标题块；</li>
     *   <li><b>文件卡片折行拼接</b>：调用 {@link #mergeWrappedFileCards(List)} 合并多行折行文件名，并剔除文件大小、客户端角标等卡片元数据；</li>
     *   <li><b>角色归类与纯净文本装配</b>：跳过顶部重复出现的标题文本，依据时间/撤回正则判定 {@link MessageRole#SYSTEM}，依据 {@code minX >= leftRightBoundary} 判定右侧 {@link MessageRole#OPERATOR}，其余归为左侧 {@link MessageRole#TEACHER}（同时收集文件列表），最终按行拼接生成 {@code cleanChatText}。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（纯内存计算与结构转换，无持久化状态）；</li>
     *   <li>权限校验：本方法无安全注解，由入口控制器 {@code EduPrintRecordController#ocrParse} 通过 {@code @PreAuthorize} 校验 {@code edu:record:add} 权限；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid}；对 {@code chatBlocks == null}、{@code headerBlock == null} 及 {@code imgWidth <= splitX} 等异常入参做内置容错。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code chatBlocks} 为空或 {@code null} 时返回空字段的 {@link ChatDialogContext}（集合均为非空空列表，{@code cleanChatText} 为 {@code ""}），避免下游空指针；</li>
     *   <li>{@code imgWidth <= splitX}（如 {@code ImageIO} 解码失败传入 {@code imgWidth = 0}）时，{@code chatAreaWidth} 回退取 {@code imgWidth}，不抛出除零或负宽异常；</li>
     *   <li>未显式抛出受检异常（{@code ChatLayoutSegmenter#getMinX/getMinY} 内部已对空 {@code BoxPoint} 防御）。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code POST /edu/record/ocr-parse} → {@code EduPrintRecordController#ocrParse(MultipartFile)} → {@code EduOcrServiceImpl#parseScreenshot(MultipartFile)} → {@link #parse}；</li>
     *       <li>{@code EduOcrServiceImpl#filterAndAssembleChatText(OcrResult, int, int)}（单元测试 {@code OcrParseTest} 兼容入口）→ {@link #parse}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@link #parseHeaderTitle(String)}、{@link #mergeWrappedFileCards(List)}、{@link ChatLayoutSegmenter#getMinX(TextBlock)}、{@link ChatLayoutSegmenter#getMinY(TextBlock)}；</li>
     *   <li>下游交互：无 Mapper 与数据库表交互，无外部 HTTP 调用；</li>
     *   <li>返回流向：返回的 {@link ChatDialogContext} 在 {@code EduOcrServiceImpl#parseScreenshot} 中用于向 {@code ChatMessageNormalizer#normalize(ctx.cleanChatText)} 输送纯净文本，并依据 {@code ctx.operatorMessages} 将操作员消息标记为 {@code "operator"} 后交由 {@code ChatPrefillParser#parse} 生成预填任务队列；在旧兼容路径中亦曾直接输入 {@link EduPrintIntentExtractor#extract} 与 {@link ChatSessionSegmenter#segment}。</li>
     * </ul>
     *
     * @param chatBlocks  经版面切分后的主聊天区域 OCR 文本块列表（可为 {@code null} 或空，内部复制排序不修改原列表）
     * @param headerBlock 版面切分器识别出的主聊天区顶部联系人标题块（可为 {@code null}，为空时将在顶部扫描兜底识别）
     * @param splitX      左侧会话栏与右侧主聊天区的水平分界像素横坐标（单栏手机截图通常为 {@code 0}）
     * @param imgWidth    原始截图宽度（像素）；若图片尺寸读取失败可传入 {@code 0}
     * @param imgHeight   原始截图高度（像素）；若图片尺寸读取失败可传入 {@code 0}
     * @return {@link ChatDialogContext} 对话拓扑上下文（非 {@code null}，包含联系人标题、角色消息分类、文件清单与纯净文本）
     */
    public static ChatDialogContext parse(List<TextBlock> chatBlocks, TextBlock headerBlock, int splitX, int imgWidth, int imgHeight) 
    {
        ChatDialogContext ctx = new ChatDialogContext();
        // 无主聊天区文本块时提前返回空上下文，避免后续排序与遍历产生无意义开销
        if (chatBlocks == null || chatBlocks.isEmpty()) 
        {
            return ctx;
        }

        // 1. 解析顶部 Header 联系人信息
        if (headerBlock != null) 
        {
            ctx.header = parseHeaderTitle(headerBlock.getText());
        }

        // 2. 将文本块按 Y 从小到大排序（垂直时间流向）
        // 复制新列表排序，避免直接篡改上游 SegmentResult.chatBlocks 的集合顺序
        List<TextBlock> sortedBlocks = new ArrayList<>(chatBlocks);
        sortedBlocks.sort((b1, b2) -> {
            int y1 = ChatLayoutSegmenter.getMinY(b1);
            int y2 = ChatLayoutSegmenter.getMinY(b2);
            // OCR 对同一水平行内不同文字块的 Y 坐标检测常有几像素抖动，设置 10px 容差视作同行并按从左到右排列
            if (Math.abs(y1 - y2) <= 10) 
            {
                return Integer.compare(ChatLayoutSegmenter.getMinX(b1), ChatLayoutSegmenter.getMinX(b2));
            }
            return Integer.compare(y1, y2);
        });

        // 当 imgWidth 有效且大于分栏线时扣除左侧会话栏宽度，仅基于主聊天区宽度计算左右气泡分界
        int chatAreaWidth = imgWidth > splitX ? (imgWidth - splitX) : imgWidth;
        // 经验阈值 0.58：微信/IM 界面中本人发送的绿色气泡文本起始 X 通常位于主聊天区右半侧（>= 58% 宽度处），左侧消息及文件卡片起始 X 偏左，居中时间线在下方通过正则先行截获
        int leftRightBoundary = splitX + (int) (chatAreaWidth * 0.58);

        // 如果 header 未从 Segmenter 明确传入，扫描最顶部第一行非系统字作为 Header
        if (ctx.header == null) 
        {
            for (TextBlock tb : sortedBlocks) 
            {
                int y = ChatLayoutSegmenter.getMinY(tb);
                // 兼容低分辨率（固定 120px）与高清长截图（12% 高度）两种顶部标题区域范围
                if (y <= Math.max(120, imgHeight * 0.12)) 
                {
                    HeaderInfo h = parseHeaderTitle(tb.getText());
                    // 仅当成功提取出教师候选或学科特征时才采信为有效联系人标题，防止误把普通状态栏文字当成 Header
                    if (h != null && (h.teacherCandidate != null || h.subject != null)) 
                    {
                        ctx.header = h;
                        break;
                    }
                }
            }
        }

        // 3. 多行折叠文件名预处理合并（解决微信文件卡片因为文件名长换成两行的问题）
        List<MergedBlock> mergedList = mergeWrappedFileCards(sortedBlocks);

        StringBuilder cleanChatTextBuilder = new StringBuilder();

        // 4. 角色与消息归类
        for (MergedBlock mb : mergedList) 
        {
            int minX = mb.minX;
            int minY = mb.minY;
            String text = mb.text.trim();

            if (text.isEmpty()) continue;

            // 过滤掉最顶部的窗口控制按钮或单独的 Header
            // 仅限制在顶部 9%/100px 范围内去重，避免把聊天正文中教师提及自己姓名的话误过滤
            if (minY <= Math.max(100, imgHeight * 0.09) && ctx.header != null && text.contains(ctx.header.rawTitle)) 
            {
                continue;
            }

            ChatMessage msg = new ChatMessage();
            msg.text = text;
            msg.x = minX;
            msg.y = minY;
            msg.isFile = mb.isFile;

            // 系统消息（撤回提示、时间戳）
            // 优先于左右分栏判断：居中时间戳的 minX 有时可能落在分界线附近，必须先按文本特征归入 SYSTEM
            if (text.matches("^(?:星期[一二三四五六日天]|\\d{1,2}:\\d{2}|\\d{4}年\\d{1,2}月\\d{1,2}日).*") ||
                text.contains("撤回了一条消息") || text.contains("领取了你的红包")) 
            {
                msg.role = MessageRole.SYSTEM;
            }
            // 右侧绿色气泡操作员（minX > leftRightBoundary）
            else if (minX >= leftRightBoundary) 
            {
                msg.role = MessageRole.OPERATOR;
                ctx.operatorMessages.add(msg);
            }
            // 左侧申请人气泡或文件
            else 
            {
                msg.role = MessageRole.TEACHER;
                ctx.teacherMessages.add(msg);
                // 仅收集左侧申请方发出的文件卡片，保证文件清单反映教师待印原稿
                if (mb.isFile) 
                {
                    ctx.fileList.add(text);
                }
            }

            ctx.allMessages.add(msg);
            cleanChatTextBuilder.append(text).append("\n");
        }

        ctx.cleanChatText = cleanChatTextBuilder.toString().trim();
        return ctx;
    }

    /**
     * 解析聊天窗口顶部的联系人标题，从中拆解年级、学科与教师姓名/称谓候选
     * <p>
     * 支持多段分隔式（如 {@code "英语 刘珉"}、{@code "普高部-高三-周珲"}、{@code "高一1班-张伟"}）以及紧凑连写式（如 {@code "徐老师"}、{@code "英语刘珉"}、{@code "高三周珲"}）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li><b>空值与装饰符清洗</b>：对 {@code raw} 判空后去除首尾微信返回箭头（{@code <}、{@code ‹}）、括号（{@code (}、{@code 【}）及省略号，清洗后为空则直接返回 {@code null}；</li>
     *   <li><b>模式 1（多段分隔匹配）</b>：按空格、短横线、下划线、全角减号及斜杠切分；若存在 2 个及以上片段，逐段匹配 {@link #GRADES}、{@link #SUBJECTS}，并对非部门/非指令噪点片段剥离年级与学科前缀后作为 {@code teacherCandidate}；</li>
     *   <li><b>模式 2（单段/紧凑词汇匹配）</b>：在整串中依次剥离首个命中的年级和学科关键字，剩余文本若非空且通过 {@link #isDepartmentOrNoise(String)} 过滤，则写入 {@code teacherCandidate}。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务/权限/校验注解：无（纯静态字符串解析方法，由上游 {@code EduPrintRecordController#ocrParse} 控制接口鉴权）。</li>
     * </ul>
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>{@code raw} 为 {@code null}、空串或仅含窗口符号时直接返回 {@code null}，不抛出异常；</li>
     *   <li>多段分隔场景中若多个片段均非噪点（如 {@code "普高部-张伟"} 中部门已在 {@code isDepartmentOrNoise} 过滤，若遇到未收录的别名片段），后面的合法片段会覆盖前者，通常姓名位于备注末尾从而保证取到真实教师姓名；</li>
     *   <li>模式 1 中若包含 {@code "高一1班"} 等带数字片段，{@code isDepartmentOrNoise} 会因含数字将其拦截，避免把班级误当教师姓名。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/ocr-parse} → {@code EduPrintRecordController#ocrParse} → {@code EduOcrServiceImpl#parseScreenshot} / {@code EduOcrServiceImpl#filterAndAssembleChatText} → {@link #parse(List, TextBlock, int, int, int)} → 本方法；</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}、{@link #isDepartmentOrNoise(String)}、常量 {@link #GRADES} 与 {@link #SUBJECTS}；</li>
     *   <li>下游交互：无数据库与外部接口交互；</li>
     *   <li>返回流向：赋值给 {@link ChatDialogContext#header}，用于顶部标题行去重过滤，并供旧兼容链路 {@link EduPrintIntentExtractor} 提取默认年级、学科与教师候选。</li>
     * </ul>
     *
     * @param raw OCR 识别出的顶部标题原始文本（可为 {@code null} 或带前后装饰符号）
     * @return {@link HeaderInfo} 标题解析结果；入参为空或清洗后无有效字符时返回 {@code null}
     */
    public static HeaderInfo parseHeaderTitle(String raw) 
    {
        if (StringUtils.isEmpty(raw)) return null;
        String t = raw.trim();
        // 过滤常见的微信顶部前缀后缀（如 "<"、"‹"、"..."、"(3)"），避免返回按钮图标或未读角标污染联系人名
        t = t.replaceAll("^(?:<|‹|\\(|«|<|【)?\\s*", "").replaceAll("[】)）>»…\\s]+$", "");
        if (t.isEmpty()) return null;

        HeaderInfo h = new HeaderInfo();
        h.rawTitle = t;

        // 模式 1：用空格、横线、下划线、斜杠分隔（如 "英语 刘珉"、"高三英语 刘珉"、"普高部-高三-周珲"、"高一-张伟"）
        String[] tokens = t.split("[\\s\\-_—－/]+");
        if (tokens.length >= 2) 
        {
            for (String tok : tokens) 
            {
                String tk = tok.trim();
                if (tk.isEmpty()) continue;

                // 提取年级
                for (String g : GRADES) 
                {
                    if (tk.contains(g)) 
                    {
                        h.grade = g;
                        break;
                    }
                }
                // 提取学科
                for (String sub : SUBJECTS) 
                {
                    if (tk.contains(sub)) 
                    {
                        h.subject = sub;
                        break;
                    }
                }
                // 提取教师姓名/称谓
                if (!isDepartmentOrNoise(tk)) 
                {
                    // 剔除紧邻拼接在姓名之前的年级/学科前缀（如 "高三英语刘珉" 拆分后的 "高三英语刘珉" 片段），仅保留纯姓名或称谓
                    String cleaned = tk.replaceAll("^(?:高[一二三]|初[一二三])", "").replaceAll("(?:语文|数学|英语|物理|化学|生物|历史|地理|政治)", "").trim();
                    if (!cleaned.isEmpty()) 
                    {
                        h.teacherCandidate = cleaned;
                    }
                }
            }
        } 
        else 
        {
            // 模式 2：单一词汇或紧凑词汇（如 "徐老师"、"王贤武"、"英语刘珉"、"高三周珲"）
            for (String g : GRADES) 
            {
                if (t.contains(g)) 
                {
                    h.grade = g;
                    // 从标题串中移除已识别的年级词，防止后续将年级并入教师候选名
                    t = t.replace(g, "");
                    break;
                }
            }
            for (String sub : SUBJECTS) 
            {
                if (t.contains(sub)) 
                {
                    h.subject = sub;
                    // 同理移除学科词，仅余下纯人名或“X老师”
                    t = t.replace(sub, "");
                    break;
                }
            }
            t = t.trim();
            if (!t.isEmpty() && !isDepartmentOrNoise(t)) 
            {
                h.teacherCandidate = t;
            }
        }

        return h;
    }

    /**
     * 判断标题片段或候选词是否属于学校部门名称、印刷指令或界面噪点（非教师人名）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>空串直接视为噪点（返回 {@code true}）；</li>
     *   <li>拦截包含数字或印刷量词/动词（如 {@code 份}、{@code 打}、{@code 印}、{@code 张}）的片段，避免兜底扫顶栏时误将聊天正文当作联系人；</li>
     *   <li>长度超过 6 个字且不以 {@code "老师"} 结尾的长文本视为普通句子而非人名；</li>
     *   <li>拦截常见部门后缀（{@code 部/处/组/室/校}）、部门关键字（{@code 教务/普高/年级}）及微信固定系统词（{@code 微信/文件/群聊}）。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：无注解（私有纯字符串规则判定方法）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #parseHeaderTitle(String)}；</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：返回布尔判定结果给 {@link #parseHeaderTitle(String)}，决定是否采纳该片段作为 {@link HeaderInfo#teacherCandidate}。</li>
     * </ul>
     *
     * @param s 待检测的标题片段或清洗后文本（可为 {@code null}）
     * @return {@code true} 表示属于部门、指令或噪点应过滤；{@code false} 表示可作为教师候选名
     */
    private static boolean isDepartmentOrNoise(String s) 
    {
        if (StringUtils.isEmpty(s)) return true;
        // 含数字（如“1班”、“20份”）或常见印刷请求字眼时，几乎不可能是教师姓名，直接排除
        if (s.matches(".*(?:\\d|份|分|打|印|请|麻烦|张|本|套).*")) return true;
        // 中文姓名及常规称谓通常不超过 6 字，超长串往往是误扫入顶部的普通对话文本
        if (s.length() > 6 && !s.endsWith("老师")) return true;
        return s.endsWith("部") || s.endsWith("处") || s.endsWith("组") || s.endsWith("室") || 
               s.endsWith("校") || s.contains("教务") || s.contains("普高") || s.contains("年级") ||
               s.equals("微信") || s.equals("文件") || s.equals("群聊");
    }

    /**
     * 折行合并中间态文本块（用于文件卡片多行合并后保留首行坐标与文件标识）
     */
    private static class MergedBlock 
    {
        /** 合并后的完整文本内容 */
        String text;
        /** 首行或扩展名所在块的左边界横坐标（px） */
        int minX;
        /** 合并后整个消息块的最上方纵坐标（px，回溯合并折行时更新为首行 minY） */
        int minY;
        /** 是否为已识别的文档文件卡片 */
        boolean isFile;
    }

    /**
     * 文件卡片折行无缝拼接与卡片元数据去噪处理
     * <p>
     * 针对微信文件卡片长文件名被拆成两行或多行识别的场景（例如第一行 {@code "9.30 8班辅导阅读理解（科"}，第二行 {@code "技发明类）.docx"}；
     * 或第一行 {@code "Book2 Unit3高频词默"}，第二行 {@code "写.docx"}），按坐标邻近与左对齐规则回溯拼接，同时过滤卡片底部的体积/端标识杂音。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li><b>扩展名尾行命中</b>：利用 {@code fileExtPattern} 匹配常见办公文档后缀（{@code doc/docx/pdf/wps/xls/xlsx/ppt/pptx}），容忍 OCR 将点号误识为逗号、句号或顿号；</li>
     *   <li><b>OCR 形近字符纠偏</b>：将独立前缀 {@code "次"} 还原为常见的文件名重复副本标记 {@code "（2）"}，并标准化拼接为 {@code prefix + "." + ext}；</li>
     *   <li><b>前序折行回溯拼接</b>：自结果列表尾部向上循环检查前驱块，若垂直距离 {@code 0 < dy <= 55}、水平左对齐偏差 {@code dx <= 40}，且前驱块既不是另一个文件、也不属于系统时间戳/日常应答或打印份数指令，则将其作为文件名前半段拼接到头部并同步上移 {@code y}；</li>
     *   <li><b>文件名空白规整</b>：消除扩展名点号前的多余空格（如 {@code "(S) .docx"} → {@code "(S).docx"}），构建 {@code isFile = true} 的 {@link MergedBlock}；</li>
     *   <li><b>非文件块元数据过滤</b>：若未命中扩展名，过滤文件大小（如 {@code 15.1K}）、来源角标（{@code 微信电脑版}）及文件图标单字（{@code W}/{@code X}/{@code P}/{@code PDF}），其余保留为普通消息块。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：无注解（私有纯内存预处理方法；假定入参 {@code blocks} 已按纵坐标大致升序排列，且非 {@code null}）。
     * <p>
     * 异常与边界处理：
     * <ul>
     *   <li>单个 {@link TextBlock#getText()} 为 {@code null} 时安全降级为空字符串 {@code ""}；</li>
     *   <li>通过 {@link #isSystemOrNoiseText(String)} 与 {@link #isPrintCountInstruction(String)} 阻断回溯，避免把贴在文件卡片上方的时间戳或“请打50份”文字误并入文件名。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #parse(List, TextBlock, int, int, int)}（在完成坐标时间流排序与顶部标题提取后调用）；</li>
     *   <li>内部依赖：{@link ChatLayoutSegmenter#getMinX(TextBlock)}、{@link ChatLayoutSegmenter#getMinY(TextBlock)}、{@link #isSystemOrNoiseText(String)}、{@link #isPrintCountInstruction(String)}；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回 {@link MergedBlock} 列表供 {@link #parse} 执行顶部标题过滤、左右气泡分栏与 {@link ChatDialogContext#fileList} 提取。</li>
     * </ul>
     *
     * @param blocks 按时间流（Y 坐标升序）排列后的主聊天区 {@link TextBlock} 列表
     * @return 合并折行文件名并剔除卡片元数据后的 {@link MergedBlock} 有序列表
     */
    private static List<MergedBlock> mergeWrappedFileCards(List<TextBlock> blocks) 
    {
        List<MergedBlock> list = new ArrayList<>();
        // 容错匹配常见办公文档后缀：OCR 常将 "." 误识为 ","/"。"/"、" 或在后缀后附带多余标点
        Pattern fileExtPattern = Pattern.compile("(?i)^(.*?)\\s*[.,，。、]?\\s*(docx?|pdf|wps|xlsx?|pptx?)[.,，。、\\s]*$");

        for (int i = 0; i < blocks.size(); i++) 
        {
            TextBlock tb = blocks.get(i);
            String txt = tb.getText() != null ? tb.getText().trim() : "";
            int x = ChatLayoutSegmenter.getMinX(tb);
            int y = ChatLayoutSegmenter.getMinY(tb);

            Matcher m = fileExtPattern.matcher(txt);
            if (m.find()) 
            {
                String prefix = m.group(1).trim();
                String ext = m.group(2).toLowerCase();
                // 常见 OCR 混淆修复：如 "(2)" 误识为 "次"（例如换行后第二行仅剩 "(2).docx" 时易被识别为 "次.docx"）
                if ("次".equals(prefix)) 
                {
                    prefix = "（2）";
                }
                String fullFileName = (prefix.isEmpty() ? "" : prefix) + "." + ext;

                // 检查上一行（及前序折行）是否为文件名前半段
                // 微信文件卡片中的折行文字：垂直距离在 15~55 像素以内，水平左对齐偏差 <= 40px
                while (!list.isEmpty()) 
                {
                    MergedBlock prev = list.get(list.size() - 1);
                    int dy = y - prev.minY;
                    int dx = Math.abs(x - prev.minX);
                    // 仅回溯垂直紧邻（55px 内）且左对齐（40px 内）的非文件、非噪音、非份数指令文本，确保只合并同一张文件卡片的折行标题
                    if (dy > 0 && dy <= 55 && dx <= 40 && !prev.isFile 
                        && !fileExtPattern.matcher(prev.text).find()
                        && !isSystemOrNoiseText(prev.text)
                        && !isPrintCountInstruction(prev.text)) 
                    {
                        fullFileName = prev.text.trim() + fullFileName;
                        // 将合并块的 Y 上移至首行坐标，使后续若存在三行折行时仍能保持正确行距判断与时间顺序
                        y = prev.minY;
                        list.remove(list.size() - 1);
                    } 
                    else 
                    {
                        break;
                    }
                }

                // 规整文件名：去除扩展名前的多余空格，如 "(S) .docx" -> "(S).docx"
                fullFileName = fullFileName.replaceAll("\\s+\\.", ".").trim();

                MergedBlock mb = new MergedBlock();
                mb.text = fullFileName;
                mb.minX = x;
                mb.minY = y;
                mb.isFile = true;
                list.add(mb);
            } 
            else 
            {
                // 排除常见的微信文件卡片元数据（如 "15.1K"、"26.0K"、"微信电脑版"、"W" 单字图标），防止这些附属标签被当作独立聊天消息或干扰文件折行判断
                if (txt.matches("(?i)^(?:\\d+(?:\\.\\d+)?\\s*(?:k|m|g|kb|mb|gb)|微信电脑版|微信手机版|电脑版|手机版|[wxp]|pdf)$")) 
                {
                    continue;
                }
                MergedBlock mb = new MergedBlock();
                mb.text = txt;
                mb.minX = x;
                mb.minY = y;
                mb.isFile = false;
                list.add(mb);
            }
        }
        return list;
    }

    /**
     * 判断文本是否属于系统时间戳、撤回提示或日常礼貌/确认短语（用作文件折行回溯边界保护）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>空字符串直接返回 {@code true}；</li>
     *   <li>匹配星期、时分、年月日及“昨天/前天”等微信时间分割线；</li>
     *   <li>匹配“好的/收到/印完了/印好了/谢谢”等高频短回复及撤回系统消息，防止这些紧邻文件卡片上方出现的气泡被误拼接为文件名前缀。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：无注解（私有纯规则判定方法）。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #mergeWrappedFileCards(List)}；</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：返回布尔值给 {@link #mergeWrappedFileCards} 的 {@code while} 回溯条件，用于终止向前合并。</li>
     * </ul>
     *
     * @param text 待检测的前驱文本块内容（可为 {@code null}）
     * @return {@code true} 表示属于时间戳或日常应答噪点（不可并入文件名）；{@code false} 表示允许继续参与折行合并判定
     */
    private static boolean isSystemOrNoiseText(String text) 
    {
        if (StringUtils.isEmpty(text)) return true;
        String t = text.trim();
        // 时间戳
        if (t.matches("^(?:星期[一二三四五六日天]|\\d{1,2}:\\d{2}|\\d{4}年|昨天|前天).*")) return true;
        // 常见操作员/日常应答
        if (t.equals("好的") || t.equals("收到") || t.equals("印完了") || t.equals("印好了") || 
            t.equals("谢谢") || t.equals("谢谢！") || t.equals("谢谢!") || t.contains("撤回了一条消息")) 
        {
            return true;
        }
        return false;
    }

    /**
     * 判断文本是否包含明确的打印份数指令（用作文件折行回溯边界保护）
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>对 {@code text} 判空并去首尾空白；</li>
     *   <li>通过正则匹配“各印/打/打印/帮忙打/需要 + 阿拉伯或中文数字（含 OCR 将 {@code 0} 误识为字母 {@code O}）+ 份/分/张/本/套”模式。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：无注解（私有纯规则判定方法）。
     * <p>
     * 异常与边界处理：入参为 {@code null} 或空串时直接返回 {@code false}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link #mergeWrappedFileCards(List)}；</li>
     *   <li>内部依赖：{@link StringUtils#isEmpty(String)}；</li>
     *   <li>下游交互：无；</li>
     *   <li>返回流向：返回布尔值给 {@link #mergeWrappedFileCards}，防止文件卡片正上方教师发送的“打印50份”文字气泡被吞并进文件名。</li>
     * </ul>
     *
     * @param text 待检测的前驱文本块内容（可为 {@code null}）
     * @return {@code true} 表示包含打印数量指令（禁止并入文件名）；{@code false} 表示未匹配到数量指令
     */
    private static boolean isPrintCountInstruction(String text) 
    {
        if (StringUtils.isEmpty(text)) return false;
        String t = text.trim();
        // 兼容 OCR 将数字 "0" 误识别为大写字母 "O"（如 "5O份"）以及将 "份" 误识为 "分" 的常见识别偏差
        return t.matches("(?i).*(?:各(?:印|打)?|打|印|打印|帮忙印|帮忙打|需要)\\s*([0-9O]{1,5}|[一二两三四五六七八九十百]+)\\s*(?:份|分|张|本|套).*");
    }
}
