package com.doupi.recruit.service;

import com.doupi.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 访校预约学校规则解析器单元测试类。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与访校预约模块）<br>
 * <b>所属分层：</b>单元测试（{@code Service} 层领域规则值对象 {@link AppointmentRules} 的纯内存单测）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 验证 {@link AppointmentRules#parse(String, String)} 在正常配置投影与异常配置“fail-closed（失效即拒绝）”场景下的行为正确性，确保：
 * <ol>
 *   <li>公开规则视图 {@link AppointmentRules#publicView()} 仅向前端投影安全的公开字段，自动剥离如 {@code internalPhone} 等内部配置字段；</li>
 *   <li>当基础配置或时段配额 JSON 缺失、为空、字段类型含糊（如浮点数天数、字符串布尔值）、数值越界或时段重名时，一律抛出 HTTP 503 {@link ServiceException} 阻断服务，绝不降级使用伪造的默认名额。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>JUnit 5 Jupiter（{@link Test}、{@link Assertions}）：提供单元测试执行与异常/结果断言；</li>
 *   <li>{@link AppointmentRules}：被测核心领域值对象与配置解析器；</li>
 *   <li>{@link ServiceException}：平台统一业务异常载体，用于断言 503 配置不可用状态码。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 保障招生访校预约规则在研发与 CI 构建阶段持续满足安全底线，防止管理员误配或数据库空配置导致家长端看到错误的可预约名额或泄露内部字段。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试运行器在构建与回归测试阶段触发（无生产请求直接调用测试类）；生产链路对应 {@code MiniPublicController#rules}（{@code GET /api/v1/public/appointment-rules}）、{@code MiniPublicController#create}（{@code POST /api/v1/public/appointments}）、{@code AppointmentMetaHandler} 与 {@code ConfigHandler} → {@link MiniPublicService#rules()} → {@link AppointmentRules#parse(String, String)}。</li>
 *   <li><b>下游依赖：</b>直接调用 {@link AppointmentRules#parse(String, String)} 及其返回值方法 {@link AppointmentRules#openDaysAhead()}、{@link AppointmentRules#needAudit()}、{@link AppointmentRules#quota(String)}、{@link AppointmentRules#publicView()}；纯内存执行，不依赖数据库表（生产数据源为 {@code doupi_recruit_config}）与外部网络。</li>
 * </ul></p>
 */
class AppointmentRulesTest {
    /**
     * 验证公开视图投影仅保留安全公开字段并正确提取基础规则与时段配额。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>构造包含 {@code openDaysAhead=14}、{@code needAudit=true} 的基础配置 JSON，以及携带额外内部敏感字段 {@code internalPhone:"hidden"} 的时段配额 JSON；</li>
     *   <li>调用 {@link AppointmentRules#parse(String, String)} 解析为不可变规则对象；</li>
     *   <li>依次断言 {@code openDaysAhead}、{@code needAudit}、指定时段 {@code "上午"} 的 {@code quota} 值正确，且 {@code publicView()} 序列化结果中不包含 {@code "hidden"} 内部字段。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}（通过 JUnit 断言验证预期行为，异常时单测失败）。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无安全权限注解、无 Bean Validation 注解（测试方法由 {@code @Test} 驱动）。</p>
     * <p><b>异常与边界处理：</b>本用例覆盖正常合法配置与冗余内部字段剥离边界；若解析意外抛出 {@link ServiceException} 或字段未过滤则测试失败。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎调度执行；生产等价链路为 {@code GET /api/v1/public/appointment-rules}（或 {@code appointment.meta} 网关动作）→ {@link MiniPublicService#rules()} → {@link AppointmentRules#parse(String, String)} 与 {@link AppointmentRules#publicView()}。</li>
     *   <li><b>内部依赖：</b>{@link AppointmentRules#parse(String, String)}、{@link AppointmentRules#openDaysAhead()}、{@link AppointmentRules#needAudit()}、{@link AppointmentRules#quota(String)}、{@link AppointmentRules#publicView()}。</li>
     *   <li><b>下游交互：</b>无数据库表或第三方接口交互（纯内存 JSON 解析与白名单字段投影）。</li>
     *   <li><b>返回流向：</b>无返回值，断言结果直接反馈至 JUnit 测试报告。</li>
     * </ul></p>
     */
    @Test void projectsOnlyPublicSlotFields() {
        // 故意注入 internalPhone="hidden" 非白名单字段，验证 publicView() 仅投影 name/maxQuota 而不透传内部配置
        var rules = AppointmentRules.parse("{\"openDaysAhead\":14,\"needAudit\":true}",
                "[{\"name\":\"上午\",\"maxQuota\":1,\"internalPhone\":\"hidden\"}]");
        assertEquals(14, rules.openDaysAhead());
        assertTrue(rules.needAudit());
        assertEquals(1, rules.quota("上午"));
        assertFalse(rules.publicView().toString().contains("hidden"));
    }
    /**
     * 验证缺失、格式畸形或存在歧义的预约规则配置均按 fail-closed 原则抛出 503 异常。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>遍历五组非法 {@code basic_config} 样本（{@code null}、空对象 {@code {}}、超上限 {@code 61} 天、小数 {@code 1.5} 天、字符串类型的布尔值 {@code "false"}），搭配合法时段配置调用 {@link AppointmentRules#parse(String, String)}，断言均抛出状态码为 {@code 503} 的 {@link ServiceException}；</li>
     *   <li>遍历三组非法 {@code time_slots} 样本（空数组 {@code []}、配额为 {@code 0}、存在重名时段 {@code "上午"}），搭配合法基础配置调用 {@code parse}，断言均抛出 {@link ServiceException}。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}（通过 {@link Assertions#assertThrows} 捕获并核验 {@link ServiceException}）。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无安全权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>覆盖空指针、缺键、数值越界（上限 60 天 / 下限 1 名额）、类型模糊（小数与字符串布尔）及重复键歧义等边界，验证被测方法全部捕获运行时异常并收敛为 503 {@link ServiceException}。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎调度执行；生产等价链路为 {@code POST /api/v1/public/appointments} → {@code VisitorAppointmentService#create} → {@link MiniPublicService#rules()} → {@link AppointmentRules#parse(String, String)}。</li>
     *   <li><b>内部依赖：</b>{@link AppointmentRules#parse(String, String)}、{@link ServiceException#getCode()}。</li>
     *   <li><b>下游交互：</b>无数据库表或第三方服务交互（生产中 {@code basic}/{@code slots} 来源表 {@code doupi_recruit_config}）。</li>
     *   <li><b>返回流向：</b>被测方法抛出 {@link ServiceException} 并由 {@code assertThrows} 捕获断言，验证服务不会返回伪造配额。</li>
     * </ul></p>
     */
    @Test void missingMalformedAndAmbiguousRulesFailClosed() {
        // 覆盖 null、缺字段、超过 60 天上限、非整数(1.5)以及字符串形式的布尔值("false")，确保类型与范围均严格受控
        for (String basic : new String[]{null, "{}", "{\"openDaysAhead\":61,\"needAudit\":true}",
                "{\"openDaysAhead\":1.5,\"needAudit\":true}", "{\"openDaysAhead\":14,\"needAudit\":\"false\"}"}) {
            var e = assertThrows(ServiceException.class, () -> AppointmentRules.parse(basic,"[{\"name\":\"上午\",\"maxQuota\":1}]"));
            assertEquals(503,e.getCode());
        }
        // 覆盖空时段列表、0 配额以及同日重名时段歧义，防止出现“无名额却放行”或“同名时段配额冲突”
        for (String slots : new String[]{"[]", "[{\"name\":\"上午\",\"maxQuota\":0}]",
                "[{\"name\":\"上午\",\"maxQuota\":1},{\"name\":\"上午\",\"maxQuota\":2}]"}) {
            assertThrows(ServiceException.class, () -> AppointmentRules.parse("{\"openDaysAhead\":14,\"needAudit\":false}",slots));
        }
    }
}
