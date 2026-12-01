package com.doupi.edu.service.impl.ocr;

import java.util.ArrayList;
import java.util.List;
import com.benjaminwan.ocrlibrary.OcrResult;
import com.benjaminwan.ocrlibrary.Point;
import com.benjaminwan.ocrlibrary.TextBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 桌面聊天窗口自适应版面切分器
 * <p>
 * 所属模块：doupi-edu（教务管理 - 文印登记与智能预填子模块）<br>
 * 所属分层：ServiceImpl（OCR 版面预处理组件，位于 {@code com.doupi.edu.service.impl.ocr}）
 * </p>
 *
 * <h3>核心职责与整体功能定位</h3>
 * 负责智能检测桌面多栏聊天应用（如 PC 微信、钉钉等）的窗口版面结构，自适应计算左侧会话列表与右侧主聊天区的分割边界 {@code splitX}，
 * 剥离左侧导航栏、搜索框与会话列表，并定位右侧主聊天窗口顶部联系人标题块 {@code headerBlock} 与底部工具栏噪点；
 * 彻底克服写死固定屏幕宽度比例（如 31%）在高清屏（1080P/2K/4K）或窗口缩放场景下误切聊天消息的致命缺陷。
 *
 * <h3>依赖的核心组件 / 工具 / 第三方库</h3>
 * <ul>
 *   <li>RapidOCR 数据结构：{@link OcrResult}（识别结果集合）、{@link TextBlock}（单文本框及其多边形顶点）、{@link Point}（二维坐标点）；</li>
 *   <li>日志框架：SLF4J {@link Logger} / {@link LoggerFactory}；</li>
 *   <li>JDK 标准集合与数学工具：{@link ArrayList}、{@link List}、{@link Math}。</li>
 * </ul>
 *
 * <h3>业务定位与适用场景</h3>
 * 作为微信聊天截图离线 OCR 解析管线的第一道前置清洗关卡，同时兼容电脑端双栏/三栏截图与手机端单栏竖屏截图，
 * 为后续对话拓扑角色建模（区分教师与操作员气泡）提供干净的主聊天区域文本框序列。
 *
 * <h3>【调用总览】</h3>
 * <ul>
 *   <li><b>上游调用方</b>：
 *     <ul>
 *       <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl#parseScreenshot(org.springframework.web.multipart.MultipartFile)}（由 {@code EduPrintRecordController#ocrParse} 触发）；</li>
 *       <li>{@code com.doupi.edu.service.impl.EduOcrServiceImpl#filterAndAssembleChatText(OcrResult, int, int)}（静态兼容入口）；</li>
 *       <li>{@code ChatTopologyParser#parse} 与 {@code ChatTopologyParser#mergeWrappedFileCards}（调用本类坐标极值工具方法 {@link #getMinX}、{@link #getMinY}）；</li>
 *       <li>单元测试 {@code OcrParseTest}（直接调用 {@link #getMinX}、{@link #getMaxX}、{@link #getMinY}、{@link #getMaxY}，并间接调用 {@link #segment}）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系</b>：
 *     <ul>
 *       <li>仅读取 RapidOCR 输出的内存对象 {@link OcrResult}、{@link TextBlock}、{@link Point}；</li>
 *       <li>无数据库表操作，无外部 HTTP/第三方网络服务调用。</li>
 *     </ul>
 *   </li>
 * </ul>
 */
public class ChatLayoutSegmenter 
{
    /** SLF4J 日志记录器，用于输出桌面多栏切分命中的分割边界与标题识别摘要 */
    private static final Logger log = LoggerFactory.getLogger(ChatLayoutSegmenter.class);

    /**
     * 聊天窗口版面切分结果载体 DTO
     * <p>
     * 所属模块：doupi-edu（教务管理 - 文印智能预填子模块）<br>
     * 所属分层：Entity/Domain/DTO/VO（内部静态传输结构，无对应数据库表与字段）
     * </p>
     */
    public static class SegmentResult 
    {
        /**
         * 左侧会话列表与右侧主聊天区域的垂直分割线 X 坐标（像素）。
         * <p>无对应数据库字段；单栏手机截图或未检测到多栏特征时为 {@code 0}，桌面多栏截图时为自适应计算出的分割边界像素值。</p>
         */
        public int splitX;

        /**
         * 经过左侧栏剥离和底部工具栏噪点过滤后保留的主聊天区域文本框列表。
         * <p>无对应数据库字段；永远初始化为非空 {@link List}（无有效块时为空列表），供 {@code ChatTopologyParser} 进行气泡排序与角色切分。</p>
         */
        public List<TextBlock> chatBlocks;

        /**
         * 检测到的右侧主聊天窗口顶部联系人/群聊标题文本框（如“英语 刘珉”、“徐老师”）。
         * <p>无对应数据库字段；未识别到合法顶部标题时为 {@code null}，由下游拓扑解析器在聊天区顶部兜底扫描。</p>
         */
        public TextBlock headerBlock;
    }

    /**
     * 自适应切分出右侧主聊天窗口中的文本块
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li><b>空结果防御</b>：若 {@code ocrResult} 或其 {@code textBlocks} 为空，直接返回 {@code splitX = 0} 且 {@code chatBlocks} 为空的初始结果对象；</li>
     *   <li><b>终端形态粗筛</b>：若图片宽度小于 480px，判定为手机单栏竖屏或局部气泡截图，不做左右分割，全量保留所有文本块；</li>
     *   <li><b>左侧会话栏特征探测</b>：遍历所有文本框，基于相对坐标比例检测三类特征（左上角搜索框、左侧纵列时间戳、未读数/语音/小程序摘要），累计会话栏最右边界 {@code maxSessionListX} 与多栏判定标志 {@code isMultiColumn}；</li>
     *   <li><b>主窗口顶部标题定位</b>：在多栏场景下，扫描顶部区域且位于会话栏右侧的文本块，排除右上角窗口控制按钮、单字符杂音与系统时间电量，选取最靠左的合法文本块作为 {@code headerBlock}；</li>
     *   <li><b>自适应边界 {@code splitX} 计算</b>：结合 {@code headerBlock} 左边界微调与 {@code maxSessionListX} 安全边距确定 {@code splitX}（兜底按 35% 屏宽），记录切分日志；</li>
     *   <li><b>主聊天区过滤提取</b>：保留 {@code minX >= computedSplitX} 的文本块，并剔除高图底部（{@code Y >= 0.93 * imgHeight}）的桌面输入框工具栏图标单字/数字杂音。</li>
     * </ol>
     * <p>
     * 事务、权限与参数校验：
     * <ul>
     *   <li>事务控制：无 {@code @Transactional}（纯内存坐标计算）；</li>
     *   <li>权限校验：无安全注解，由上游控制器 {@code EduPrintRecordController#ocrParse} 统一鉴权（{@code @PreAuthorize("@ss.hasPermi('edu:record:add')")}）；</li>
     *   <li>参数校验：无 {@code @Validated}/{@code @Valid} 注解。</li>
     * </ul>
     * <p>
     * 边界情况与异常处理：
     * <ul>
     *   <li>当 {@code ocrResult == null} 或无文本框时安全短路返回空结果；</li>
     *   <li>注意：若调用方传入 {@code imgWidth <= 0}，会被 {@code imgWidth >= 480} 短路并直接保留全部文本框，避免后续 {@code / imgWidth} 触发除零问题；若 {@code imgWidth >= 480} 且 {@code imgHeight == 0}，步长计算中 {@code minY / 0.0} 会得到 {@code Infinity}，使顶部搜索框比例条件不命中但仍可通过时间戳与宽度逻辑安全运行，不抛异常；</li>
     *   <li>纯静态无状态方法，无共享可变全局状态，多线程并发调用安全；不主动抛出受检异常。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /edu/record/ocr-parse} → {@code EduPrintRecordController#ocrParse} → {@code EduOcrServiceImpl#parseScreenshot}（以及静态兼容方法 {@code EduOcrServiceImpl#filterAndAssembleChatText}、单元测试 {@code OcrParseTest}）；</li>
     *   <li>内部依赖：本类 {@link #getMinX(TextBlock)}、{@link #getMaxX(TextBlock)}、{@link #getMinY(TextBlock)}；</li>
     *   <li>下游交互：无数据库表与外部网络接口交互（仅读取 {@link OcrResult} 与 {@link TextBlock} 内存坐标）；</li>
     *   <li>返回流向：返回 {@link SegmentResult} 至 {@code EduOcrServiceImpl}，其 {@code chatBlocks}、{@code headerBlock} 与 {@code splitX} 立即传入 {@code ChatTopologyParser#parse} 进行对话气泡归类。</li>
     * </ul>
     *
     * @param ocrResult RapidOCR 引擎输出的原始 OCR 结果对象，允许为 {@code null}
     * @param imgWidth  原始截图像素宽度（像素）；小于 480 时视为单栏或局部截图，直接全量保留
     * @param imgHeight 原始截图像素高度（像素）；用于顶部标题、搜索框及底部工具栏噪点的垂直比例判定
     * @return {@link SegmentResult} 版面切分结果（含 {@code splitX}、{@code chatBlocks}、{@code headerBlock}），永远不为 {@code null}
     */
    public static SegmentResult segment(OcrResult ocrResult, int imgWidth, int imgHeight) 
    {
        SegmentResult res = new SegmentResult();
        res.chatBlocks = new ArrayList<>();
        res.splitX = 0;

        if (ocrResult == null || ocrResult.getTextBlocks() == null || ocrResult.getTextBlocks().isEmpty()) 
        {
            return res;
        }

        List<TextBlock> allBlocks = ocrResult.getTextBlocks();

        // 1. 判断是否可能为电脑桌面版窗口截图（宽度 >= 480 即可，避免因用户将窗口拉窄或截图比例方正而误判）
        boolean isPossibleDesktop = imgWidth >= 480;
        if (!isPossibleDesktop) 
        {
            // 手机单栏竖屏截图或局部窄聊天气泡截图，无需分割，全图直接保留
            res.chatBlocks.addAll(allBlocks);
            return res;
        }

        // 2. 检测是否存在典型的左侧会话栏特征：
        //    特征 A: 左上角搜索栏（支持 "Q 搜索"、"Q 搜素"、"搜索"、"Search"、以 Q 开头等，X < 0.35 * imgWidth）
        //    特征 B: 左侧纵向垂直堆叠的会话时间戳列表（支持 09/30, 9/30, 14:56, 昨天, 星期X，X 在 0.10~0.48 * imgWidth）
        //    特征 C: 左侧会话条目中的语音通话/小程序/未读数标记
        int maxSessionListX = -1;
        boolean hasLeftSearch = false;
        int leftTimestampCount = 0;

        for (TextBlock tb : allBlocks) 
        {
            int minX = getMinX(tb);
            int maxX = getMaxX(tb);
            int minY = getMinY(tb);
            double rx = (double) minX / imgWidth;
            double ry = (double) minY / imgHeight;
            String text = tb.getText() != null ? tb.getText().trim() : "";

            // 搜索框特征：桌面端微信/钉钉搜索栏固定位于窗口左上角（左 35% 宽度、上 20% 高度以内），且放大镜图标常被 OCR 识作字母 Q/q
            if (rx <= 0.35 && ry <= 0.20) 
            {
                if (text.contains("搜") || text.matches("(?i)^[qQ].*") || text.toLowerCase().contains("search")) 
                {
                    hasLeftSearch = true;
                    maxSessionListX = Math.max(maxSessionListX, maxX);
                }
            }

            // 左侧会话列表中的时间戳（支持月日 09/30、时分 14:56、昨天、星期X）；rx >= 0.10 用于跳过最左侧头像图标区，<= 0.48 覆盖窄窗拉宽比例
            if (rx >= 0.10 && rx <= 0.48 && 
                text.matches("^(?:\\d{1,2}:\\d{2}|\\d{1,2}/\\d{1,2}|\\d{4}/\\d{1,2}/\\d{1,2}|昨天|前天|星期[一二三四五六日天]).*")) 
            {
                leftTimestampCount++;
                maxSessionListX = Math.max(maxSessionListX, maxX);
            }

            // 会话列表中的功能性标记（如 "[语音通话]"、"[小程序]"、"[图片]"、"[999+条]"），用于辅助扩张会话栏右边界以防切半
            if (rx <= 0.35 && (text.matches("^\\[?\\d+\\+?条?\\].*") || text.contains("[语音") || text.contains("[小程序]") || text.contains("[图片]"))) 
            {
                maxSessionListX = Math.max(maxSessionListX, maxX);
            }
        }

        // 仅当命中搜索栏或至少 2 条左侧会话时间戳时才认定为多栏桌面窗口，防止聊天正文里偶然出现的时间文本触发误切
        boolean isMultiColumn = hasLeftSearch || leftTimestampCount >= 2;
        if (!isMultiColumn) 
        {
            // 未检测到左侧多栏特征，保留全部文本块
            res.chatBlocks.addAll(allBlocks);
            return res;
        }

        // 3. 寻找右侧主聊天窗口顶部的标题块 Header（如 "李心雨老师"、"英语 刘珉"、"普高部-高三-周珲"、"徐老师" 等）
        //    在桌面微信中，主聊天窗口标题位于左侧会话栏右方（X > maxSessionListX），且位于顶部（Y <= 0.15 * imgHeight 或 Y <= 130）
        TextBlock bestHeader = null;
        int minHeaderX = Integer.MAX_VALUE;

        for (TextBlock tb : allBlocks) 
        {
            int minX = getMinX(tb);
            int minY = getMinY(tb);
            double rx = (double) minX / imgWidth;
            String text = tb.getText() != null ? tb.getText().trim() : "";

            // 容忍标题微略向左侧会话栏投影（减 30px）以适配不同 DPI 缩放，同时下限 180px 避开左侧导航栏头像
            if (minY <= Math.max(130, imgHeight * 0.15) && minX > Math.max(180, maxSessionListX - 30)) 
            {
                // 排除窗口最右上角的控制按钮（如最小化、最大化、关闭、置顶钉子、AI工具栏等，通常 X > 0.82 * imgWidth）
                if (rx > 0.82) continue;

                // 排除单个字符/数字等杂音（如右上角可能出现的 "1"、"x"、"-"）
                if (text.length() <= 1) continue;

                // 排除系统时间电量等干扰
                if (text.matches("^(?:\\d{1,2}:\\d{2}|上午|下午|5G|4G|WiFi|wifi|\\d+%).*")) continue;

                // 同一顶部高度内可能存在右侧辅助按钮文字，取最靠左的文本块即为联系人标题
                if (minX < minHeaderX) 
                {
                    minHeaderX = minX;
                    bestHeader = tb;
                }
            }
        }

        res.headerBlock = bestHeader;

        // 4. 自适应计算精确的分割边界 SplitX
        int computedSplitX;
        if (bestHeader != null) 
        {
            // 主聊天区边界在标题左侧约 25 像素（为标题左侧留出气泡内边距），但必须大于会话列表最右边界加 5px 安全间隙
            computedSplitX = Math.max(minHeaderX - 25, maxSessionListX > 0 ? maxSessionListX + 5 : 0);
        } 
        else if (maxSessionListX > 0) 
        {
            // 未定位到标题时直接以会话栏最右边界外扩 15px 作为分割线，防止将联系人名称残留切入聊天区
            computedSplitX = maxSessionListX + 15;
        } 
        else 
        {
            // 极端情况下既无标题又无有效会话右边界时，退化为 35% 经验屏宽比例
            computedSplitX = (int) (imgWidth * 0.35);
        }

        res.splitX = computedSplitX;
        log.info("自适应版面切分成功：检测到电脑版多栏窗口，主聊天区起始边界 SplitX = {}（图片总宽度: {}, 会话列表右边界: {}, 标题: {}）", 
            computedSplitX, imgWidth, maxSessionListX, bestHeader != null ? bestHeader.getText() : "无");

        // 5. 提取所有属于主聊天区域的文本块
        for (TextBlock tb : allBlocks) 
        {
            if (getMinX(tb) >= computedSplitX) 
            {
                int minY = getMinY(tb);
                // 排除电脑桌面版窗口最底部的工具栏图标杂音（如输入框下方表情、截图、剪刀、AI等按钮 OCR 出来的单字/数字杂音）
                if (imgHeight >= 500 && minY >= imgHeight * 0.93) 
                {
                    String t = tb.getText() != null ? tb.getText().trim() : "";
                    // 仅当底部区域不包含至少连续两个汉字（如“发送”或有效中文消息）且较短时才视为按钮图标噪点予以剔除
                    if (t.length() <= 3 || !t.matches(".*[\\u4e00-\\u9fa5]{2,}.*")) 
                    {
                        continue;
                    }
                }
                res.chatBlocks.add(tb);
            }
        }

        return res;
    }

    /**
     * 获取 OCR 文本框外接多边形的最小 X 坐标（左边界）
     * <p>
     * 核心业务逻辑步骤：遍历 {@link TextBlock#getBoxPoint()} 四角/多边形顶点集合，取 {@code pt.getX()} 最小值。
     * <p>
     * 事务/权限/校验：无（纯静态坐标辅助方法）。
     * <p>
     * 边界情况：当 {@code tb} 或 {@code tb.getBoxPoint()} 为 {@code null} 时返回 {@code 0}；若顶点集合非空，返回最小 X；若顶点集合为空列表，返回 {@link Integer#MAX_VALUE}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #segment(OcrResult, int, int)}、{@code ChatTopologyParser#parse}、{@code ChatTopologyParser#mergeWrappedFileCards}、单元测试 {@code OcrParseTest}；</li>
     *   <li>内部依赖：无（调用 {@link TextBlock#getBoxPoint()} 与 {@link Point#getX()}）；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回文本框左边界像素坐标，用于左右分栏判定、气泡排序及左对齐偏差校验。</li>
     * </ul>
     *
     * @param tb RapidOCR 单个识别文本块对象，允许为 {@code null}
     * @return 文本框最小 X 坐标（像素）；{@code tb} 或顶点列表为空引用时返回 {@code 0}
     */
    public static int getMinX(TextBlock tb) 
    {
        int min = Integer.MAX_VALUE;
        if (tb == null || tb.getBoxPoint() == null) return 0;
        for (Point pt : tb.getBoxPoint()) 
        {
            min = Math.min(min, pt.getX());
        }
        return min;
    }

    /**
     * 获取 OCR 文本框外接多边形的最大 X 坐标（右边界）
     * <p>
     * 核心业务逻辑步骤：遍历 {@link TextBlock#getBoxPoint()} 顶点集合，取 {@code pt.getX()} 最大值。
     * <p>
     * 事务/权限/校验：无（纯静态坐标辅助方法）。
     * <p>
     * 边界情况：当 {@code tb} 或 {@code tb.getBoxPoint()} 为 {@code null} 时返回 {@code 0}；若顶点集合为空列表，返回 {@link Integer#MIN_VALUE}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #segment(OcrResult, int, int)}、单元测试 {@code OcrParseTest}；</li>
     *   <li>内部依赖：无（调用 {@link TextBlock#getBoxPoint()} 与 {@link Point#getX()}）；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回文本框右边界像素坐标，用于推算左侧会话列表最右边界 {@code maxSessionListX}。</li>
     * </ul>
     *
     * @param tb RapidOCR 单个识别文本块对象，允许为 {@code null}
     * @return 文本框最大 X 坐标（像素）；{@code tb} 或顶点列表为空引用时返回 {@code 0}
     */
    public static int getMaxX(TextBlock tb) 
    {
        int max = Integer.MIN_VALUE;
        if (tb == null || tb.getBoxPoint() == null) return 0;
        for (Point pt : tb.getBoxPoint()) 
        {
            max = Math.max(max, pt.getX());
        }
        return max;
    }

    /**
     * 获取 OCR 文本框外接多边形的最小 Y 坐标（上边界）
     * <p>
     * 核心业务逻辑步骤：遍历 {@link TextBlock#getBoxPoint()} 顶点集合，取 {@code pt.getY()} 最小值。
     * <p>
     * 事务/权限/校验：无（纯静态坐标辅助方法）。
     * <p>
     * 边界情况：当 {@code tb} 或 {@code tb.getBoxPoint()} 为 {@code null} 时返回 {@code 0}；若顶点集合为空列表，返回 {@link Integer#MAX_VALUE}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：本类 {@link #segment(OcrResult, int, int)}、{@code ChatTopologyParser#parse}、{@code ChatTopologyParser#mergeWrappedFileCards}、单元测试 {@code OcrParseTest}；</li>
     *   <li>内部依赖：无（调用 {@link TextBlock#getBoxPoint()} 与 {@link Point#getY()}）；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回文本框上边界像素坐标，用于垂直时间流向排序、顶部标题判定及折行文件卡片行距计算。</li>
     * </ul>
     *
     * @param tb RapidOCR 单个识别文本块对象，允许为 {@code null}
     * @return 文本框最小 Y 坐标（像素）；{@code tb} 或顶点列表为空引用时返回 {@code 0}
     */
    public static int getMinY(TextBlock tb) 
    {
        int min = Integer.MAX_VALUE;
        if (tb == null || tb.getBoxPoint() == null) return 0;
        for (Point pt : tb.getBoxPoint()) 
        {
            min = Math.min(min, pt.getY());
        }
        return min;
    }

    /**
     * 获取 OCR 文本框外接多边形的最大 Y 坐标（下边界）
     * <p>
     * 核心业务逻辑步骤：遍历 {@link TextBlock#getBoxPoint()} 顶点集合，取 {@code pt.getY()} 最大值。
     * <p>
     * 事务/权限/校验：无（纯静态坐标辅助方法）。
     * <p>
     * 边界情况：当 {@code tb} 或 {@code tb.getBoxPoint()} 为 {@code null} 时返回 {@code 0}；若顶点集合为空列表，返回 {@link Integer#MIN_VALUE}。
     * <p>
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：单元测试 {@code OcrParseTest}；</li>
     *   <li>内部依赖：无（调用 {@link TextBlock#getBoxPoint()} 与 {@link Point#getY()}）；</li>
     *   <li>下游交互：无数据库与外部接口调用；</li>
     *   <li>返回流向：返回文本框下边界像素坐标，供测试或布局校验计算文本框高度。</li>
     * </ul>
     *
     * @param tb RapidOCR 单个识别文本块对象，允许为 {@code null}
     * @return 文本框最大 Y 坐标（像素）；{@code tb} 或顶点列表为空引用时返回 {@code 0}
     */
    public static int getMaxY(TextBlock tb) 
    {
        int max = Integer.MIN_VALUE;
        if (tb == null || tb.getBoxPoint() == null) return 0;
        for (Point pt : tb.getBoxPoint()) 
        {
            max = Math.max(max, pt.getY());
        }
        return max;
    }
}
