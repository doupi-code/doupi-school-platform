package com.doupi.recruit.service;

import com.alibaba.fastjson2.JSON;
import com.doupi.common.exception.ServiceException;
import java.math.BigDecimal;
import java.util.*;

/**
 * 访校预约学校规则值对象与严格解析器（后端分层：Service / 领域规则值对象 Record）
 * <p>
 * 所属模块：{@code doupi-recruit}（招生与访校预约模块）。<br>
 * 核心职责：封装并严格校验学校配置的访校预约基础规则（提前开放天数、是否需要审核）与预约时段配额列表，
 * 对外提供安全的只读规则查询与公开视图投影。遵循「fail-closed（配置缺失或异常即拒绝服务）」原则，
 * 当学校配置缺失、格式错误或含糊不清时绝不伪造默认可预约名额。<br>
 * 核心依赖组件：
 * <ul>
 *   <li>{@link JSON}（Fastjson2）：负责解析配置表中的 {@code basic_config} 与 {@code time_slots} JSON 字符串；</li>
 *   <li>{@link BigDecimal}：用于对 JSON 数值做精确整型转换，拦截小数与溢出值；</li>
 *   <li>{@link ServiceException}：在规则配置非法时统一抛出 HTTP 503 业务异常阻断预约流程。</li>
 * </ul>
 * 业务定位与适用场景：用于微信小程序端获取公开预约规则、以及家长端提交访校预约时校验预约日期范围、
 * 时段合法性、时段名额上限与初始审批状态（{@code PENDING} / {@code APPROVED}）。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@link MiniPublicService#rules()}：从配置表读取 {@code basic_config} 与 {@code time_slots} 并调用 {@link #parse(String, String)}；</li>
 *       <li>{@link VisitorAppointmentService#create(Map, String)}：获取规则并校验预约日期、查询时段配额 {@link #quota(String)} 及判断是否需要审核 {@link #needAudit()}；</li>
 *       <li>{@code MiniPublicController#rules()}（{@code GET /api/v1/public/appointment-rules}）：调用 {@link #publicView()} 投影为小程序公开数据结构；</li>
 *       <li>单元测试：{@code AppointmentRulesTest}、{@code VisitorAppointmentServiceTest}。</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖：无数据库或外部 HTTP 调用，纯内存解析与校验（配置原文由调用方 {@link MiniPublicService} 通过 {@code MiniPublicMapper#config(String)} 从 {@code doupi_recruit_config} 读取）。</li>
 * </ul>
 *
 * @param openDaysAhead 允许家长提前预约的天数上限（对应配置 {@code basic_config.openDaysAhead}，约束为 {@code 1..60} 的精确整数）
 * @param needAudit     预约提交后是否需要学校审核（对应配置 {@code basic_config.needAudit}，必须为严格布尔类型；{@code true} 时初始状态为 {@code PENDING}，{@code false} 时直接为 {@code APPROVED}）
 * @param timeSlots     已校验去重的开放预约时段与名额配额不可变列表（对应配置 {@code time_slots}，至少 1 个、最多 50 个时段）
 */
public record AppointmentRules(int openDaysAhead, boolean needAudit, List<Slot> timeSlots) {
    /**
     * 单个访校预约时段配额定义（不可变值对象）
     * <p>
     * 所属模块：{@code doupi-recruit}（后端分层：Service 嵌套领域 Record）。<br>
     * 核心职责：描述单个开放预约时段的展示名称（已去除首尾空白）及其单日最大接待名额上限。
     * </p>
     *
     * @param name     时段名称（如 {@code "上午"}、{@code "下午"}；非空白字符串，长度 {@code <= 64}，同一学校配置内唯一）
     * @param maxQuota 该时段每日最大可预约名额数（约束为 {@code 1..100000} 的精确正整数）
     */
    public record Slot(String name, int maxQuota) {}

    /**
     * 严格解析并校验学校访校预约规则 JSON 配置
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>解析基础规则字符串 {@code basic} 为 {@link Map}，校验并提取 {@code openDaysAhead}（严格整数，范围 {@code [1, 60]}）；</li>
     *   <li>校验 {@code needAudit} 必须为 {@link Boolean} 实例（拒绝字符串 {@code "true"} 或数字等含糊类型）；</li>
     *   <li>解析时段配置字符串 {@code slots} 为 {@link List}，校验其非空且时段数量不超过 {@code 50}；</li>
     *   <li>逐项校验时段对象必须为 {@link Map}，包含非空白、长度不超过 {@code 64} 的字符串 {@code name}，且去除首尾空格后在列表内不重复；</li>
     *   <li>校验每个时段的 {@code maxQuota} 为 {@code [1, 100000]} 范围内的精确整数，构造不可变 {@link Slot} 列表并返回 {@link AppointmentRules}。</li>
     * </ol>
     * 事务与校验说明：无事务、无权限注解；本方法本身即充当底层配置的严格反序列化校验器。<br>
     * 异常与边界处理：任何 JSON 语法错误、空字符串/空指针（如 {@code JSON.parseObject(null, ...)} 返回 {@code null} 触发 {@link NullPointerException}）、
     * 字段缺失、类型不符、超范围或时段重名均先抛出 {@link IllegalArgumentException}（或其它 {@link RuntimeException}），
     * 并统一在 {@code catch} 块转换为 HTTP 状态码 {@code 503} 的 {@link ServiceException}，防止向下游暴露伪造的默认可约状态。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /api/v1/public/appointment-rules} → {@link MiniPublicController#rules()} → {@link MiniPublicService#rules()} → 本方法；</li>
     *       <li>{@code POST /api/v1/public/appointments} → {@link MiniPublicController#create} → {@link VisitorAppointmentService#create} → {@link MiniPublicService#rules()} → 本方法；</li>
     *       <li>{@code AppointmentRulesTest} / {@code VisitorAppointmentServiceTest} 单测直接调用。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@link JSON#parseObject(String, Class)}、{@link JSON#parseArray(String)}、{@link #integer(Object, int)}、{@link List#copyOf(Collection)}。</li>
     *   <li>下游交互：无直接数据表访问；其输入的 {@code basic}/{@code slots} 由上游从 {@code doupi_recruit_config} 表读取。</li>
     *   <li>返回流向：返回不可变 {@link AppointmentRules} 实例供 {@link MiniPublicService#rules()} 及预约创建校验链使用。</li>
     * </ul>
     *
     * @param basic 基础规则 JSON 字符串（对应 {@code doupi_recruit_config} 中 {@code config_key='basic_config'} 的值），须包含整数 {@code openDaysAhead} 与布尔值 {@code needAudit}
     * @param slots 时段配额 JSON 数组字符串（对应 {@code doupi_recruit_config} 中 {@code config_key='time_slots'} 的值），须包含 {@code 1..50} 个 {@code {name, maxQuota}} 对象
     * @return 校验通过的不可变 {@link AppointmentRules} 实例
     * @throws ServiceException 当配置缺失、JSON 非法或任意校验规则不满足时抛出，固定携带错误码 {@code 503}
     */
    public static AppointmentRules parse(String basic, String slots) {
        try {
            // 若 basic 为 null 或非 JSON 对象，b 为 null，后续 b.get(...) 将触发 NPE 并被统一收敛为 503 ServiceException
            Map<?,?> b=JSON.parseObject(basic,Map.class);
            // 提前预约天数上限设为 60 天，防止管理员误配超大数值导致开放跨度失控
            int days=integer(b.get("openDaysAhead"),60);
            // 使用 instanceof Boolean 严格模式匹配，拒绝 "true"/"false" 字符串或 0/1 等模糊类型
            if (!(b.get("needAudit") instanceof Boolean audit)) throw new IllegalArgumentException();
            List<?> input=JSON.parseArray(slots);
            // 至少开放 1 个时段且上限 50 个，防止空配置无可用时段或恶意超大数组耗尽内存
            if (input==null || input.isEmpty() || input.size()>50) throw new IllegalArgumentException();
            // 使用 Set<String> 对去空白后的时段名称做唯一性去重，防止同一时段配置多条不同配额造成歧义
            Set<String> names=new HashSet<>(); List<Slot> out=new ArrayList<>();
            for (Object value:input) {
                if (!(value instanceof Map<?,?> s) || !(s.get("name") instanceof String name)
                        || name.isBlank() || name.length()>64 || !names.add(name.trim())) throw new IllegalArgumentException();
                // 单时段日接待配额上限设为 100000，既满足超大场次需求又避免整型溢出或异常大数
                out.add(new Slot(name.trim(),integer(s.get("maxQuota"),100000)));
            }
            // 使用 List.copyOf 防御性拷贝为不可变集合，保障 Record 语义的真正不可变性
            return new AppointmentRules(days,audit,List.copyOf(out));
        // fail-closed：捕获所有运行时校验与解析异常，统一对外返回 503，绝不降级使用硬编码默认名额
        } catch (RuntimeException e) { throw new ServiceException("学校预约规则尚未正确配置，请联系学校",503); }
    }

    /**
     * 严格将配置值解析为指定闭区间 {@code [1, max]} 内的精确整数
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>校验入参 {@code value} 必须为 {@link Number} 类型（排除字符串、布尔或空值）；</li>
     *   <li>通过 {@link BigDecimal#intValueExact()} 执行无损整型转换，自动拒绝 {@code 1.5} 等小数或超出 {@code int} 范围的数值；</li>
     *   <li>校验结果必须满足 {@code 1 <= n <= max}，否则抛出异常。</li>
     * </ol>
     * 事务与校验说明：私有静态辅助方法，无事务与权限注解。<br>
     * 异常与边界处理：传入 {@code null}、非 {@link Number}、小数（{@link ArithmeticException}）或越界整数时抛出运行时异常，由外层 {@link #parse(String, String)} 统一转为 503 {@link ServiceException}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：仅由本类 {@link #parse(String, String)} 在解析 {@code openDaysAhead} 与 {@code maxQuota} 时调用。</li>
     *   <li>内部依赖：{@link BigDecimal#BigDecimal(String)}、{@link BigDecimal#intValueExact()}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回通过校验的整型值至 {@link #parse(String, String)}。</li>
     * </ul>
     *
     * @param value 待校验的原始配置字段值（期望为整数类型的 {@link Number}）
     * @param max   允许的最大整数上限（包含边界值，如提前天数上限 {@code 60} 或名额上限 {@code 100000}）
     * @return 区间 {@code [1, max]} 内的精确整型值
     * @throws IllegalArgumentException 当入参非数字或数值小于 {@code 1} / 大于 {@code max} 时抛出
     * @throws ArithmeticException      当入参为含非零小数部分或超出 {@code int} 范围的数字时由 {@code intValueExact()} 抛出
     */
    private static int integer(Object value,int max) {
        // 拒绝字符串形式数字（如 "14"），要求 JSON 配置端使用标准数值类型
        if (!(value instanceof Number)) throw new IllegalArgumentException();
        // 使用 BigDecimal.intValueExact() 禁止静默截断小数（如 1.5 -> 1），发现小数部分直接抛 ArithmeticException
        int n=new BigDecimal(value.toString()).intValueExact();
        if(n<1||n>max) throw new IllegalArgumentException(); return n;
    }

    /**
     * 根据时段名称查询该时段的最大预约配额
     * <p>
     * 核心业务逻辑步骤：遍历 {@link #timeSlots}，按精确字符串相等匹配 {@code Slot#name()}，返回首个匹配项的 {@code maxQuota}。
     * 事务与校验说明：纯内存只读方法，无事务、权限与参数校验注解。<br>
     * 边界处理：当传入 {@code name} 为 {@code null}、空串或不在已配置时段列表中时，{@code Objects/String.equals} 安全返回 {@code false}，最终兜底返回 {@code 0}（调用方据此判定该时段未开放预约）。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@link VisitorAppointmentService#create(Map, String)}（通过 {@code rules.quota(slot)} 校验用户所选时段是否开放及是否满额）；{@code AppointmentRulesTest#projectsOnlyPublicSlotFields()}。</li>
     *   <li>内部依赖：{@link #timeSlots} 流式匹配。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：返回配额整数至 {@link VisitorAppointmentService#create(Map, String)}，若为 {@code 0} 则返回 422「该时段未开放预约」。</li>
     * </ul>
     *
     * @param name 待查询的预约时段名称（可为 {@code null}，按精确字符串匹配）
     * @return 对应时段的最大预约配额；若时段未配置或入参为 {@code null} 则返回 {@code 0}
     */
    public int quota(String name) { return timeSlots.stream().filter(s->s.name().equals(name)).mapToInt(Slot::maxQuota).findFirst().orElse(0); }

    /**
     * 将预约规则投影为面向小程序/公众访客的最小公开字段视图
     * <p>
     * 核心业务逻辑步骤：仅提取 {@code openDaysAhead}、{@code needAudit} 及每个时段的 {@code name}、{@code maxQuota}，
     * 构造嵌套不可变 {@link Map} 返回，自动剔除原始 JSON 配置中可能夹带的内部敏感字段（如内部联系电话、备注等）。
     * 事务与校验说明：纯内存只读投影方法，无事务、权限与参数校验注解。<br>
     * 边界处理：由于 {@link #parse(String, String)} 已保证各字段非空且 {@code timeSlots} 至少有 1 项，返回的不可变 {@code Map.of(...)} 不会触发空值异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /api/v1/public/appointment-rules} → {@link MiniPublicController#rules()}；{@code AppointmentRulesTest#projectsOnlyPublicSlotFields()}。</li>
     *   <li>内部依赖：{@link Map#of}、{@link #timeSlots}。</li>
     *   <li>下游交互：无。</li>
     *   <li>返回流向：直接作为 {@code ApiV1Response.data} 序列化返回给微信小程序预约填报页。</li>
     * </ul>
     *
     * @return 仅包含公开字段的不可变结构化视图，固定含键：{@code openDaysAhead}（Integer）、{@code needAudit}（Boolean）、{@code timeSlots}（{@code List<Map<String, Object>>}，每项含 {@code name} 与 {@code maxQuota}）
     */
    public Map<String,Object> publicView() {
        // 显式白名单重建 Map，防止配置 JSON 中额外挂载的内部字段（如 internalPhone）透传到公开接口
        return Map.of("openDaysAhead",openDaysAhead,"needAudit",needAudit,"timeSlots",
                timeSlots.stream().map(s->Map.of("name",s.name(),"maxQuota",s.maxQuota())).toList());
    }
}