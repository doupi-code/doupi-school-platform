package com.doupi.edu.service.impl.ocr;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.doupi.common.utils.StringUtils;

/**
 * 微信文印会话轮次切分器 (ChatSessionSegmenter)
 * <p>
 * 所属模块：doupi-edu（教务管理 - 文印登记 OCR 解析子模块）<br>
 * 所属分层：ServiceImpl（业务服务实现层辅助解析组件，无状态纯静态算法类）
 * </p>
 *
 * <h3>核心职责与整体功能定位</h3>
 * <ul>
 *   <li><b>扁平消息流结构化切分</b>：将 {@link ChatTopologyParser} 产出的线性聊天消息列表（{@code allMessages}），依据跨天日期分界（如系统日期分隔条、日期文本变化、昨天/前天/星期切换）以及消息时间静默间隔，切分为多个彼此独立的文印业务轮次（{@link PrintingTurn}）；</li>
 *   <li><b>纯文字补充指令保护</b>：针对“先发一批文件，过一段时间再纯文字补充份数或单双面要求”的真实沟通习惯，在同日内即使发生时间静默超期，只要未出现新的文件消息就不切断当前文件轮次，避免指令与文件被拆散；</li>
 *   <li><b>孤立指令回填（Backfill）</b>：当某个独立轮次仅包含打印指令而无文件附件时，调用 {@link TurnIntentResolver#resolve(PrintingTurn)} 提前解析其意图，并向前寻找紧邻的带文件轮次补全缺失的份数、单双面或备注；</li>
 *   <li><b>文件零遗漏兜底</b>：在主切分完成后反向核对 {@code ctx.fileList}，确保所有已识别的附件均至少归属于一个 {@link PrintingTurn}。</li>
 * </ul>
 *
 * <h3>依赖的核心组件 / 工具 / 第三方库</h3>
 * <ul>
 *   <li><b>同包 OCR 解析协作组件</b>：{@link ChatTopologyParser}（提供 {@code ChatDialogContext}、{@code ChatMessage} 与 {@code MessageRole} 对话拓扑模型）、{@link PrintingTurn}（轮次承载模型）、{@link TurnIntentResolver}（孤立指令回填时的轮次意图预解析）；</li>
 *   <li><b>项目公共工具</b>：{@link StringUtils}（空串与空白校验）；</li>
 *   <li><b>JDK 标准库</b>：{@link LocalDateTime} 与 {@link ChronoUnit#MINUTES}（消息时间戳解析与分钟级静默间隔计算）、{@link Pattern} 与 {@link Matcher}（多格式中英文日期/时间正则抽取）。</li>
 * </ul>
 *
 * <h3>业务定位与适用场景</h3>
 * 适用于微信聊天长截图或历史导出消息中包含“一天内多批送印”“跨天连续委托文印”“文件与口头份数指令间隔发送”等复杂场景，作为单轮次意图识别前的会话边界划分器，为后续逐轮生成独立的文印预填任务项提供清晰边界。
 *
 * <h3>【调用总览】</h3>
 * <ul>
 *   <li><b>上游调用方</b>：
 *     <ul>
 *       <li>{@link EduPrintIntentExtractor#buildTaskList(ChatTopologyParser.ChatDialogContext, com.doupi.edu.domain.dto.EduPrintOcrResult, List)}：在存在文件列表时调用 {@link #segment(ChatTopologyParser.ChatDialogContext)} 将对话拆分为多个业务轮次（{@code EduPrintIntentExtractor#extract} 内部会调用 {@code buildTaskList}；当前 {@code EduOcrServiceImpl} 主流程已由 {@code ChatPrefillParser} 承接，{@code EduPrintIntentExtractor} 及其调用的本类用于兼容该抽取管线）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系</b>：
 *     <ul>
 *       <li>内存模型与同包组件：{@link ChatTopologyParser.ChatDialogContext}（只读消息流与文件列表）、{@link PrintingTurn}（构造并填充轮次对象）、{@link TurnIntentResolver#resolve(PrintingTurn)}（孤立文字轮次意图预解析）；</li>
 *       <li>公共工具：{@link StringUtils#isEmpty(String)}；</li>
 *       <li>数据访问 / 外部服务：无（本类为纯内存文本与时间线切分算法，不操作数据库表、Redis 缓存或外部 HTTP 接口）。</li>
 *     </ul>
 *   </li>
 * </ul>
 */
public class ChatSessionSegmenter 
{
    /**
     * 同一业务轮次的名义最大静默间隔阈值（单位：分钟，默认值为 8 分钟）。
     * <p>
     * 说明：本常量对外声明名义会话静默阈值 8 分钟；当前 {@link #segment(ChatTopologyParser.ChatDialogContext)}
     * 实际采用更宽松的 20 分钟（{@code diffMinutes > 20}）判定时间断层，以兼顾教师发完文件后延迟回复份数的常见间隔。
     * </p>
     */
    public static final long SESSION_SILENCE_THRESHOLD_MINUTES = 8;

    /**
     * 将对话上下文中的全部消息切分为若干个业务轮次（{@link PrintingTurn}）。
     * <p>
     * 事务 / 权限 / 校验注解：无（纯静态无状态算法方法，不涉及 Spring 事务、权限拦截、参数校验注解及数据库读写）。
     * </p>
     *
     * <h3>核心业务逻辑步骤</h3>
     * <ol>
     *   <li><b>入参判空防御</b>：若 {@code ctx} 为 {@code null} 或 {@code ctx.allMessages} 为空，直接返回空列表；</li>
     *   <li><b>顺序扫描消息流并识别双重边界</b>：
     *     <ul>
     *       <li>调用 {@link #parseMessageDateTime(String, LocalDateTime)} 与 {@link #extractDateSnippet(String)} 解析每条消息的时间点与日期片段；</li>
     *       <li><b>跨天分界（{@code isDateBoundary}）</b>：命中 {@code SYSTEM} 角色的日期/星期/昨天/前天分隔提示、提取出的日期片段与上一条不同、或文本以新星期/昨天/前天开头；</li>
     *       <li><b>时间静默断层（{@code isTimeGapBoundary}）</b>：相邻有效时间戳之差的绝对值超过 20 分钟；</li>
     *     </ul>
     *   </li>
     *   <li><b>轮次切分判定</b>：当满足“明确跨天分界且当前轮次已有文件”或“时间静默超期 + 当前为新文件消息 + 当前轮次已有文件”时，封存当前轮次并开启新轮次；同日内纯文字补充不切断前面的文件轮次；</li>
     *   <li><b>时间线与消息归集</b>：维护最近已知的 {@code lastDateSnippet} 与 {@code lastMsgTime}，为新轮次或默认 {@code "近期记录"} 补齐时间展示文本，并将消息与命中文件分别追加至当前轮次；</li>
     *   <li><b>孤立文字轮次指令回填（Backfill）</b>：遍历已切分轮次，若某轮次无文件但有消息，调用 {@link TurnIntentResolver#resolve(PrintingTurn)} 提取其中可能存在的份数、单双面与备注，并向前回填到紧邻的含文件轮次中缺失的对应字段，同时合并其消息列表；</li>
     *   <li><b>全文件兜底保障</b>：汇总所有轮次已收录的文件，若 {@code ctx.fileList} 中仍有遗漏文件，则追加到最后一个轮次（若轮次表为空则新建 0 号轮次）。</li>
     * </ol>
     *
     * <h3>边界与异常场景处理</h3>
     * <ul>
     *   <li><b>空值/空白消息</b>：{@code ctx}、{@code ctx.allMessages} 为空时返回空集合；消息对象为 {@code null} 或文本为空白时跳过，不中断遍历；</li>
     *   <li><b>缺失时间戳</b>：当消息无法解析出时间或日期时保持既有 {@code lastMsgTime}/{@code lastDateSnippet} 不变，不触发时间断层切分；</li>
     *   <li><b>并发安全性</b>：方法本身无静态可变共享状态，线程安全；但调用方传入的 {@code ctx} 及其内部集合在切分期间不应被其他线程并发修改；</li>
     *   <li><b>异常说明</b>：方法内部未显式抛出受检或自定义业务异常。</li>
     * </ul>
     *
     * <h3>【调用链路】</h3>
     * <ul>
     *   <li><b>上游调用方</b>：{@link EduPrintIntentExtractor#buildTaskList(ChatTopologyParser.ChatDialogContext, com.doupi.edu.domain.dto.EduPrintOcrResult, List)}（位于 {@code EduPrintIntentExtractor#extract} 任务构建阶段）；</li>
     *   <li><b>内部依赖</b>：调用 {@link #parseMessageDateTime(String, LocalDateTime)}、{@link #extractDateSnippet(String)} 与 {@link #extractFullTimeSnippet(String, String)}；</li>
     *   <li><b>下游交互</b>：构造并维护 {@link PrintingTurn} 列表，并在孤立指令回填阶段调用 {@link TurnIntentResolver#resolve(PrintingTurn)}；不涉及任何数据库表、缓存或第三方远程接口；</li>
     *   <li><b>返回流向</b>：返回有序的 {@code List<PrintingTurn>} 给 {@code EduPrintIntentExtractor#buildTaskList}，用于后续逐轮解析意图并生成 {@code EduPrintOcrResult.PrintTaskItem} 列表。</li>
     * </ul>
     *
     * @param ctx 对话拓扑上下文（不可为 {@code null} 才会有输出），包含按屏幕垂直流向排好序的 {@code allMessages} 及已识别的附件名称列表 {@code fileList}
     * @return 按时间流顺序切分后的业务轮次列表（非 {@code null}）；当上下文为空或无有效消息时返回空 {@link ArrayList}
     */
    public static List<PrintingTurn> segment(ChatTopologyParser.ChatDialogContext ctx) 
    {
        List<PrintingTurn> turnList = new ArrayList<>();
        // 边界防御：上下文或有序消息流为空时无需构建空轮次，直接返回空集合交由上游走兜底逻辑
        if (ctx == null || ctx.allMessages == null || ctx.allMessages.isEmpty()) 
        {
            return turnList;
        }

        // 从 0 号轮次开始顺序归集；lastMsgTime/lastDateSnippet 用于在纯时分消息缺失日期时沿用前文时间上下文
        PrintingTurn currentTurn = new PrintingTurn(0);
        LocalDateTime lastMsgTime = null;
        String lastDateSnippet = null;

        for (int i = 0; i < ctx.allMessages.size(); i++) 
        {
            ChatTopologyParser.ChatMessage m = ctx.allMessages.get(i);
            // 跳过 OCR 识别异常产生的空节点或纯空白文本块，避免干扰相邻消息的连贯性
            if (m == null || StringUtils.isEmpty(m.text)) continue;

            String text = m.text.trim();

            // 借助前序已知日期 lastMsgTime 解析当前消息的绝对/相对时间点，并单独提取标准化日期标签用于跨天比对
            LocalDateTime msgTime = parseMessageDateTime(text, lastMsgTime);
            String dateSnippet = extractDateSnippet(text);

            boolean isDateBoundary = false;
            boolean isTimeGapBoundary = false;

            // 1. 跨天分界检测（日期变化、SYSTEM 跨天系统通知、或星期切换）
            // 微信截图中的居中系统时间条往往只标注“星期三”或“昨天”，不会重复完整年月日，因此需结合 SYSTEM 角色优先判别
            if (m.role == ChatTopologyParser.MessageRole.SYSTEM && 
                (text.matches("^(?:星期[一二三四五六日天]|周[一二三四五六日天]|昨天|前天|\\d{4}年|\\d{1,2}月).*"))) 
            {
                isDateBoundary = true;
            } 
            // 若成功抽出标准化日期（如 2026-09-15 或 09-15）且与上一已知日期不同，说明对话已跨天
            else if (dateSnippet != null && lastDateSnippet != null && !dateSnippet.equals(lastDateSnippet)) 
            {
                isDateBoundary = true;
            }
            // 兼容未被归类为 SYSTEM 的居中相对日期气泡（如普通文本气泡形式的“星期四 09:12”），只要前序日期前缀不同即视为跨天
            else if (text.matches("^(?:星期[一二三四五六日天]|周[一二三四五六日天]|昨天|前天).*") && lastDateSnippet != null && !text.startsWith(lastDateSnippet)) 
            {
                isDateBoundary = true;
            }

            // 2. 静默时间差检测（相隔超过 20 分钟）
            // 魔法值 20（分钟）：相较名义阈值 SESSION_SILENCE_THRESHOLD_MINUTES（8 分钟）放宽至 20 分钟，
            // 用于包容老师连续传多个大附件或课间短暂讨论后再发送下一份文件，避免同一批送印被过度切碎；
            // 取绝对值是因为在缺失年份/跨月回退至默认基准日期时，相邻时间差可能出现负值
            if (msgTime != null && lastMsgTime != null) 
            {
                long diffMinutes = Math.abs(ChronoUnit.MINUTES.between(lastMsgTime, msgTime));
                if (diffMinutes > 20) 
                {
                    isTimeGapBoundary = true;
                }
            }

            // 双重判定文件身份：优先信任拓扑解析标记 m.isFile，同时兼容仅出现在 ctx.fileList 中的折叠/合并文件名
            boolean isFileMsg = m.isFile || (ctx.fileList != null && ctx.fileList.contains(text));

            // 切分新轮次规则：
            // A. 明确跨天分界（日期变动、昨天/前天/不同年月日）且当前轮次已有文件，必须切分；
            // B. 时间静默超期：仅当【当前消息是新文件】时才切分新轮次！
            //    同日内的纯文字发言（没有新文件材料到达）绝不能切断前面的文件轮次，它是对前面文件的意图补充（如“单面打印，25 份”）！
            //    同时要求 currentTurn 已有文件才执行切分，防止开篇连续出现多条日期/系统消息时产生无文件的空轮次
            boolean shouldSplit = false;
            if (isDateBoundary && !currentTurn.getFiles().isEmpty()) 
            {
                shouldSplit = true;
            } 
            else if (isTimeGapBoundary && isFileMsg && !currentTurn.getFiles().isEmpty()) 
            {
                shouldSplit = true;
            }

            if (shouldSplit) 
            {
                // 封存已收集完毕的前序轮次，并按列表长度递增分配连续 turnIndex
                turnList.add(currentTurn);
                currentTurn = new PrintingTurn(turnList.size());
            }

            // 更新最近的时间线状态
            // 仅在提取到非空日期片段时覆盖 lastDateSnippet，使后续纯时分消息能继承同一天的日期前缀
            if (dateSnippet != null) 
            {
                lastDateSnippet = dateSnippet;
            }
            if (msgTime != null) 
            {
                lastMsgTime = msgTime;
                // 若当前轮次尚未绑定具体时间（仍为占位默认值 "近期记录"）或本消息是轮次首条消息，则刷新为更完整的时间展示串
                if ("近期记录".equals(currentTurn.getTimeSnippet()) || currentTurn.getMessages().isEmpty()) 
                {
                    currentTurn.setTimeSnippet(extractFullTimeSnippet(text, lastDateSnippet));
                }
            }

            // 记录消息与文件（保持原始文本流顺序，供 TurnIntentResolver 后续基于位置进行局部子配对）
            currentTurn.getMessages().add(m);
            if (isFileMsg) 
            {
                currentTurn.getFiles().add(text);
            }
        }

        // 加入最后一个轮次（只要包含文件或非空消息均保留，纯文字末轮可参与下一步的孤立指令回填）
        if (!currentTurn.getFiles().isEmpty() || !currentTurn.getMessages().isEmpty()) 
        {
            turnList.add(currentTurn);
        }

        // 3. 孤立指令回填处理（Backfill）：
        // 若存在只有指令而无文件材料的轮次，自动将指令回填合并到前一个缺少指令的文件轮次中
        for (int i = 0; i < turnList.size(); i++) 
        {
            PrintingTurn t = turnList.get(i);
            if (t.getFiles().isEmpty() && !t.getMessages().isEmpty()) 
            {
                // 检查该轮次中是否包含打印份数、单双面或特殊装订备注指令
                // 注：TurnIntentResolver.resolve 在 turn.getFiles().isEmpty() 时会直接返回，此处仅对存在文件的分支才会填充指令；
                // 保留此调用以兼容轮次模型在无文件情况下的扩展解析逻辑
                TurnIntentResolver.resolve(t);
                if (t.getUnifiedCount() != null || t.getUnifiedSide() != null || t.getTurnRemark() != null) 
                {
                    // 向前寻找紧邻的有文件但缺少对应指令字段的轮次，仅补缺不覆盖已有明确指令
                    for (int j = i - 1; j >= 0; j--) 
                    {
                        PrintingTurn prevTurn = turnList.get(j);
                        if (!prevTurn.getFiles().isEmpty()) 
                        {
                            if (prevTurn.getUnifiedCount() == null && t.getUnifiedCount() != null) 
                            {
                                prevTurn.setUnifiedCount(t.getUnifiedCount());
                            }
                            if (prevTurn.getUnifiedSide() == null && t.getUnifiedSide() != null) 
                            {
                                prevTurn.setUnifiedSide(t.getUnifiedSide());
                            }
                            if (prevTurn.getTurnRemark() == null && t.getTurnRemark() != null) 
                            {
                                prevTurn.setTurnRemark(t.getTurnRemark());
                            }
                            // 将补充指令消息一并并入目标文件轮次，保证后续统一解析与追溯依据完整
                            prevTurn.getMessages().addAll(t.getMessages());
                            break;
                        }
                    }
                }
            }
        }

        // 兜底保障：确保 ctx.fileList 中的每一个文件均被纳入至少一个轮次
        // 防止因文件卡片在 OCR 拓扑中以特殊形式归集（未直接命中 allMessages 循环）而导致任务清单漏打
        if (ctx.fileList != null && !ctx.fileList.isEmpty()) 
        {
            List<String> collectedFiles = new ArrayList<>();
            for (PrintingTurn t : turnList) 
            {
                collectedFiles.addAll(t.getFiles());
            }
            for (String f : ctx.fileList) 
            {
                if (!collectedFiles.contains(f)) 
                {
                    // 若整段对话尚未生成任何轮次，则创建 0 号兜底轮次承载该遗漏文件；否则挂靠到最后一个轮次
                    if (turnList.isEmpty()) 
                    {
                        PrintingTurn t = new PrintingTurn(0);
                        t.getFiles().add(f);
                        turnList.add(t);
                    } 
                    else 
                    {
                        turnList.get(turnList.size() - 1).getFiles().add(f);
                    }
                }
            }
        }

        return turnList;
    }

    /**
     * 从单条消息文本中提取标准化的日期片段（如 {@code "2026-09-15"}、{@code "09-15"}、{@code "星期三"} 或 {@code "昨天"}）。
     * <p>
     * 事务 / 权限 / 校验注解：无（纯静态无状态工具方法，无事务、权限与参数校验注解）。
     * </p>
     *
     * <h3>核心业务逻辑步骤</h3>
     * <ol>
     *   <li>若入参为空或空串则直接返回 {@code null}；</li>
     *   <li>优先匹配含完整年份的年月日格式（支持 {@code 年/月/日}、{@code -}、{@code /}、{@code .} 及可选“日/号”后缀），统一补零格式化为 {@code yyyy-MM-dd}；</li>
     *   <li>其次匹配仅有月日的格式（如 {@code 09月15日}、{@code 9.15}），补零格式化为 {@code MM-dd}；</li>
     *   <li>再其次匹配行首的星期前缀（{@code 星期一~日/天} 或 {@code 周一~日/天}）；</li>
     *   <li>最后识别以 {@code 昨天}、{@code 前天}、{@code 今天} 开头的相对日期词，截取前两个汉字返回。</li>
     * </ol>
     *
     * <h3>边界与异常场景处理</h3>
     * <ul>
     *   <li><b>空值/无日期文本</b>：返回 {@code null}，供上层保留前一消息的 {@code lastDateSnippet}；</li>
     *   <li><b>异常说明</b>：正则捕获分组严格限定为 {@code \\d{1,4}} 数字字符，不会产生 {@link NumberFormatException}；未命中任何模式时安全返回 {@code null}。</li>
     * </ul>
     *
     * <h3>【调用链路】</h3>
     * <ul>
     *   <li><b>上游调用方</b>：{@link #segment(ChatTopologyParser.ChatDialogContext)}（在逐条扫描消息流时调用，用于跨天边界判定与时间上下文继承）；</li>
     *   <li><b>内部依赖</b>：调用 {@link StringUtils#isEmpty(String)} 与 JDK {@link Pattern}/{@link Matcher}；</li>
     *   <li><b>下游交互</b>：无外部服务或数据库交互；</li>
     *   <li><b>返回流向</b>：返回给 {@link #segment(ChatTopologyParser.ChatDialogContext)} 用于更新 {@code lastDateSnippet} 及参与跨天分界比较。</li>
     * </ul>
     *
     * @param text 待提取日期的消息文本（已建议做过 {@code trim()}，允许为 {@code null} 或空串）
     * @return 标准化日期片段字符串；未包含可识别日期或入参为空时返回 {@code null}
     */
    public static String extractDateSnippet(String text) 
    {
        if (StringUtils.isEmpty(text)) return null;
        // 优先匹配完整年月日，并规范成 yyyy-MM-dd，消除“9月5日”与“09月05日”或不同分隔符带来的误判跨天
        Matcher m1 = Pattern.compile("(\\d{4})[年/\\-\\.]\\s*(\\d{1,2})[月/\\-\\.]\\s*(\\d{1,2})[日号]?").matcher(text);
        if (m1.find()) 
        {
            return m1.group(1) + "-" + String.format("%02d-%02d", Integer.parseInt(m1.group(2)), Integer.parseInt(m1.group(3)));
        }
        // 次优匹配无年份的月日表达，规范为 MM-dd，适配微信本年度历史记录仅展示月日的习惯
        Matcher m2 = Pattern.compile("(\\d{1,2})[月/\\-\\.]\\s*(\\d{1,2})[日号]?").matcher(text);
        if (m2.find()) 
        {
            return String.format("%02d-%02d", Integer.parseInt(m2.group(1)), Integer.parseInt(m2.group(2)));
        }
        // 匹配行首星期标识（仅限行首锚定，避免把正文“星期三交卷”误当成系统日期分隔条）
        Matcher mWeek = Pattern.compile("^(?:星期[一二三四五六日天]|周[一二三四五六日天])").matcher(text);
        if (mWeek.find()) 
        {
            return mWeek.group(0);
        }
        // 匹配相对日期词并截取前 2 个字符（即 "昨天"/"前天"/"今天"），屏蔽其后跟随的时分部分以便同天消息复用日期标签
        if (text.startsWith("昨天") || text.startsWith("前天") || text.startsWith("今天")) 
        {
            return text.substring(0, 2);
        }
        return null;
    }

    /**
     * 从单条消息文本解析 {@link LocalDateTime} 时间点（在缺少日期字段时结合前序已知日期进行补全）。
     * <p>
     * 事务 / 权限 / 校验注解：无（纯静态无状态时间解析方法，无事务、权限与参数校验注解）。
     * </p>
     *
     * <h3>核心业务逻辑步骤</h3>
     * <ol>
     *   <li>若入参文本为空，直接返回 {@code null}；</li>
     *   <li><b>完整年月日 + 时分解析</b>：匹配如 {@code 2026年09月15日 16:08}（兼容中文时段词“上午/下午/中午/凌晨/晚上”），若含“下午”或“晚上”且小时小于 12 则加 12 转为 24 小时制；</li>
     *   <li><b>月日 + 时分解析</b>：匹配如 {@code 09月15日 16:08}，年份优先沿用 {@code fallbackDate.getYear()}，若无前序日期则兜底使用 {@code 2026}；</li>
     *   <li><b>纯时分或相对日期 + 时分解析</b>：严格整行匹配如 {@code 星期三 11:03}、{@code 下午 2:40}、{@code 14:40}（避免正文中提到的时间数字误触发），日期部分沿用 {@code fallbackDate} 的年月日，若无前序日期则暂用基准日期 {@code 2026-01-01} 以便在同一天内计算分钟差。</li>
     * </ol>
     *
     * <h3>边界与异常场景处理</h3>
     * <ul>
     *   <li><b>非法日历值与数字异常捕获</b>：各分支均使用 {@code try-catch (Exception ignored)} 吞掉 {@link NumberFormatException} 或 {@link java.time.DateTimeException}（例如 OCR 误识出 {@code 02月30日} 或 {@code 25:99}），捕获后自动降级尝试后续模式或最终返回 {@code null}，保证单条时间戳识别瑕疵不会中断整张截图解析；</li>
     *   <li><b>12 小时制边界</b>：“上午 12:xx”/“中午 12:xx”不加 12；“下午 12:xx”因 {@code hour < 12} 为假保持 12 点，避免出现 24 点越界；</li>
     *   <li><b>并发安全性</b>：纯无状态计算，线程安全。</li>
     * </ul>
     *
     * <h3>【调用链路】</h3>
     * <ul>
     *   <li><b>上游调用方</b>：{@link #segment(ChatTopologyParser.ChatDialogContext)}（逐条消息解析 {@code msgTime} 并计算相邻消息分钟差）；</li>
     *   <li><b>内部依赖</b>：调用 {@link StringUtils#isEmpty(String)}、{@link LocalDateTime#of(int, int, int, int, int)} 与 JDK 正则引擎；</li>
     *   <li><b>下游交互</b>：无数据库或外部接口调用；</li>
     *   <li><b>返回流向</b>：返回给 {@link #segment(ChatTopologyParser.ChatDialogContext)} 用于判定 20 分钟静默断层并推进 {@code lastMsgTime}。</li>
     * </ul>
     *
     * @param text         待解析的消息文本（允许为 {@code null} 或空串）
     * @param fallbackDate 前序消息已解析出的最近时间点，用于在当前文本缺少“年”或“年月日”时提供日期上下文（允许为 {@code null}）
     * @return 解析成功的 {@link LocalDateTime} 对象；若文本不包含合法可识别时间或入参为空则返回 {@code null}
     */
    public static LocalDateTime parseMessageDateTime(String text, LocalDateTime fallbackDate) 
    {
        if (StringUtils.isEmpty(text)) return null;

        // 包含年月日与时分：2026年09月15日 16:08
        Matcher mFull = Pattern.compile("(\\d{4})[年/\\-\\.]\\s*(\\d{1,2})[月/\\-\\.]\\s*(\\d{1,2})[日号]?\\s*(?:上午|下午|中午|凌晨|晚上)?\\s*(\\d{1,2}):(\\d{1,2})").matcher(text);
        if (mFull.find()) 
        {
            try 
            {
                int year = Integer.parseInt(mFull.group(1));
                int month = Integer.parseInt(mFull.group(2));
                int day = Integer.parseInt(mFull.group(3));
                int hour = Integer.parseInt(mFull.group(4));
                int minute = Integer.parseInt(mFull.group(5));
                // 微信桌面/手机端常见“下午 4:08”“晚上 8:30”等 12 小时制显示，需在 hour < 12 时换算为 24 小时制以正确计算时间差
                if (text.contains("下午") || text.contains("晚上")) 
                {
                    if (hour < 12) hour += 12;
                }
                return LocalDateTime.of(year, month, day, hour, minute);
            } 
            // 容忍 OCR 错识导致的非法月份/日期/时分（如 13 月、32 日），避免单行时间条异常拖垮整段会话切分
            catch (Exception ignored) {}
        }

        // 包含月日与时分：09月15日 16:08
        Matcher mMonth = Pattern.compile("(\\d{1,2})[月/\\-\\.]\\s*(\\d{1,2})[日号]?\\s*(?:上午|下午|中午|凌晨|晚上)?\\s*(\\d{1,2}):(\\d{1,2})").matcher(text);
        if (mMonth.find()) 
        {
            try 
            {
                // 缺少年份时沿用前序已知年份，若尚无上下文则默认使用 2026（用于对齐相对日期计算差值）
                int year = fallbackDate != null ? fallbackDate.getYear() : 2026;
                int month = Integer.parseInt(mMonth.group(1));
                int day = Integer.parseInt(mMonth.group(2));
                int hour = Integer.parseInt(mMonth.group(3));
                int minute = Integer.parseInt(mMonth.group(4));
                if (text.contains("下午") || text.contains("晚上")) 
                {
                    if (hour < 12) hour += 12;
                }
                return LocalDateTime.of(year, month, day, hour, minute);
            } 
            catch (Exception ignored) {}
        }

        // 纯时分或带星期/相对日期的时分：星期三 11:03、14:40
        Matcher mTime = Pattern.compile("(?:(?:星期[一二三四五六日天]|周[一二三四五六日天]|昨天|前天|今天)?\\s*)?(?:上午|下午|中午|凌晨|晚上)?\\s*(\\d{1,2}):(\\d{1,2})").matcher(text);
        // 二次整行校验（^...$）：防止把普通聊天句子里的比值/时间表述（如“第3题 1:2 比例”）误识别为微信系统时间条
        if (mTime.find() && text.matches("^(?:星期[一二三四五六日天]|周[一二三四五六日天]|昨天|前天|今天)?\\s*(?:上午|下午|中午|凌晨|晚上)?\\s*\\d{1,2}:\\d{2}$")) 
        {
            try 
            {
                int hour = Integer.parseInt(mTime.group(1));
                int minute = Integer.parseInt(mTime.group(2));
                if (text.contains("下午") || text.contains("晚上")) 
                {
                    if (hour < 12) hour += 12;
                }
                if (fallbackDate != null) 
                {
                    return LocalDateTime.of(fallbackDate.getYear(), fallbackDate.getMonthValue(), fallbackDate.getDayOfMonth(), hour, minute);
                } 
                else 
                {
                    // 当整张截图首条就是纯时分（如“14:40”）时，锚定虚拟基准日 2026-01-01，确保后续纯时分消息之间仍可正确求差
                    return LocalDateTime.of(2026, 1, 1, hour, minute);
                }
            } 
            catch (Exception ignored) {}
        }

        return null;
    }

    /**
     * 组装用于前端展示的最完整时间线文本（例如 {@code "2026年09月15日 16:08"} 或 {@code "09-15 16:08"}）。
     * <p>
     * 事务 / 权限 / 校验注解：无（纯静态无状态私有辅助方法）。
     * </p>
     *
     * <h3>核心业务逻辑步骤</h3>
     * <ol>
     *   <li>若入参 {@code text} 为空，返回默认占位文案 {@code "近期记录"}；</li>
     *   <li>若 {@code text} 本身已同时包含“年+时分”或“月+时分”，说明信息完整，直接去首尾空白返回；</li>
     *   <li>若 {@code text} 仅含“时分”且已知前序日期 {@code lastDateSnippet}，则拼接为 {@code "<lastDateSnippet> <text>"}；</li>
     *   <li>其余情况原样返回 {@code text.trim()}。</li>
     * </ol>
     *
     * <h3>边界与异常场景处理</h3>
     * <ul>
     *   <li>{@code text} 为 {@code null} 或空串时安全回退为 {@code "近期记录"}；{@code lastDateSnippet} 为 {@code null} 时降级返回去空白后的原文本；不抛出任何异常。</li>
     * </ul>
     *
     * <h3>【调用链路】</h3>
     * <ul>
     *   <li><b>上游调用方</b>：{@link #segment(ChatTopologyParser.ChatDialogContext)}（在为 {@link PrintingTurn} 首次绑定或覆盖 {@code timeSnippet} 时调用）；</li>
     *   <li><b>内部依赖</b>：调用 {@link StringUtils#isEmpty(String)}；</li>
     *   <li><b>下游交互</b>：无外部服务或数据库交互；</li>
     *   <li><b>返回流向</b>：写入 {@link PrintingTurn#setTimeSnippet(String)}，最终由 {@link EduPrintIntentExtractor#buildTaskList} 在文件自身无独立邻近时间戳时回填至 {@code EduPrintOcrResult.PrintTaskItem#timeSnippet}。</li>
     * </ul>
     *
     * @param text            当前命中的时间消息文本（允许为 {@code null}）
     * @param lastDateSnippet 前序消息累计提取出的最近标准化日期片段（允许为 {@code null}）
     * @return 拼装后的时间展示字符串（非 {@code null}，空输入时固定返回 {@code "近期记录"}）
     */
    private static String extractFullTimeSnippet(String text, String lastDateSnippet) 
    {
        if (StringUtils.isEmpty(text)) return "近期记录";
        // 已自带年月日或月日与时分的完整时间条直接保留原始表达，避免二次拼接造成日期重复
        if (text.matches(".*\\d{4}年.*\\d{1,2}:\\d{2}.*") || text.matches(".*\\d{1,2}月.*\\d{1,2}:\\d{2}.*")) 
        {
            return text.trim();
        }
        // 纯时分消息借用前序已知日期标签补齐上下文，方便文印员在任务列表中区分是哪一天的“16:08”
        if (text.matches(".*\\d{1,2}:\\d{2}.*") && lastDateSnippet != null) 
        {
            return lastDateSnippet + " " + text.trim();
        }
        return text.trim();
    }
}
