package com.doupi.recruit.service;
import java.util.*;
import com.doupi.common.exception.ServiceException;
import com.doupi.recruit.handler.impl.*;
import com.doupi.recruit.mapper.MiniPublicMapper;
import com.doupi.cms.service.PublicCmsService;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
/**
 * 旧版微信网关公开内容投影安全性单元测试类。
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与访校预约模块）<br>
 * <b>所属分层：</b>单元测试（{@code Service} 与旧版网关 {@code Handler} 集成行为测试）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 验证旧版微信小程序分发器挂载的公开处理器（{@link CampusHandler}、{@link AppointmentMetaHandler}、{@link ConfigHandler}）
 * 在经由 {@link MiniPublicService} 读取公开数据时，严格遵守以下安全与一致性边界：
 * <ol>
 *   <li>未发布或不存在的校区绝不凭空构造默认兜底数据，统一返回 404；</li>
 *   <li>预约元数据与可用时段配置缺失时不臆造可用名额，统一按 503 拒绝服务；</li>
 *   <li>已发布校区的封面图与富文本介绍经过白名单域名与 XSS 标签清洗后再投影为旧版驼峰字段。</li>
 * </ol></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>JUnit 5 与 Mockito：构建 {@link MiniPublicMapper} 与 {@link PublicCmsService} 替身并断言返回值与异常码；</li>
 *   <li>{@link MiniPublicService}：被测核心公开内容聚合与清洗服务；</li>
 *   <li>{@link CampusHandler}、{@link AppointmentMetaHandler}、{@link ConfigHandler}：旧版微信网关 Action 处理器；</li>
 *   <li>{@link ServiceException}：统一业务异常，验证 404 / 503 拒绝响应。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 防止旧版 {@code /api/wx/dispatcher}（及 {@code /api/v1/wx/dispatcher}）兼容接口在迁移后退化为“硬编码兜底配置”或透传未清洗的私有文件路径、内联脚本，守住公开读取端点的安全底线。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>Maven Surefire / JUnit 5 测试运行器；对应生产请求上游为 {@code DoupiWxDispatcherController}（{@code POST /api/wx/dispatcher} 与 {@code POST /api/v1/wx/dispatcher}）。</li>
 *   <li><b>下游依赖：</b>通过 {@link CampusHandler}、{@link AppointmentMetaHandler}、{@link ConfigHandler} 调用真实 {@link MiniPublicService}，后者委托给 Mockito 模拟的 {@link MiniPublicMapper}（生产环境查询 {@code doupi_recruit_campus}、{@code doupi_recruit_config}、{@code doupi_recruit_banner}）及 {@link PublicCmsService}（Mock）。</li>
 * </ul></p>
 */
class LegacyPublicProjectionTest {
    /** 模拟的公开内容只读 Mapper（默认返回 null / 空列表，用于验证缺失与未发布边界） */
    final MiniPublicMapper mapper=mock(MiniPublicMapper.class);
    /** 注入 Mock Mapper 的真实公开内容聚合服务实例 */
    final MiniPublicService site=new MiniPublicService(mapper);
    /**
     * 验证旧版校区处理器在目标校区未发布或不存在时不会凭空构造默认校区。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>基于注入了空返回 Mock Mapper 的 {@link MiniPublicService} 构造 {@link CampusHandler}；</li>
     *   <li>传入空参数 {@code Map.of()}（触发默认 {@code campusId="default"} 查找）及 {@code null} 登录用户调用 {@link CampusHandler#handle(Map, com.doupi.common.core.domain.model.LoginUser)}；</li>
     *   <li>断言抛出 {@link ServiceException} 且状态码为 {@code 404}。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}（通过异常断言验证）。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>验证 {@code payload} 缺少 {@code campusId} 时走 {@code "default"} 兜底标识且数据库无已发布记录时严格抛出 404，不回退硬编码校园介绍。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/wx/dispatcher}（{@code campus.summary}/{@code campus.detail}）→ {@link CampusHandler#handle}。</li>
     *   <li><b>内部依赖：</b>{@link CampusHandler#handle} → {@link MiniPublicService#campus(String)}。</li>
     *   <li><b>下游交互：</b>调用 Mock {@link MiniPublicMapper#campus(String)}（生产对应表 {@code doupi_recruit_campus}）。</li>
     *   <li><b>返回流向：</b>抛出 404 {@link ServiceException} 被 {@code assertThrows} 捕获并校验错误码。</li>
     * </ul></p>
     */
    @Test void oldCampusCannotInventAnUnpublishedCampus() {
        var handler=new CampusHandler(site);
        // mapper.campus("default") 未打桩时默认返回 null，模拟校区不存在或 published!=1 的场景
        assertEquals(404,assertThrows(ServiceException.class,()->handler.handle(Map.of(),null)).getCode());
    }
    /**
     * 验证旧版预约元数据与配置处理器在配置缺失时不伪造可用接待名额。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>使用空配置的 {@link MiniPublicService} 分别调用 {@link AppointmentMetaHandler#handle} 与 {@link ConfigHandler#handle}（指定 {@code _current_action="config.getTimeSlots"}）；</li>
     *   <li>断言两个旧版动作在规则解析失败时均抛出状态码为 {@code 503} 的 {@link ServiceException}。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>当 {@code basic_config}/{@code time_slots} 均返回 {@code null} 时，{@code AppointmentRules.parse} 拒绝服务并返回 503，防止前端误以为名额充足而继续引导预约。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/wx/dispatcher}（{@code appointment.meta} / {@code config.getTimeSlots}）→ {@link AppointmentMetaHandler#handle} / {@link ConfigHandler#handle}。</li>
     *   <li><b>内部依赖：</b>{@link MiniPublicService#rules()} → {@link AppointmentRules#parse(String, String)}。</li>
     *   <li><b>下游交互：</b>调用 Mock {@link MiniPublicMapper#config(String)}（生产对应表 {@code doupi_recruit_config}）；{@link ConfigHandler} 额外注入了 Mock {@link PublicCmsService}。</li>
     *   <li><b>返回流向：</b>抛出 503 {@link ServiceException} 并由 {@code assertThrows} 校验错误码。</li>
     * </ul></p>
     */
    @Test void oldMetadataAndConfigCannotInventCapacity() {
        assertEquals(503,assertThrows(ServiceException.class,()->new AppointmentMetaHandler(site).handle(Map.of(),null)).getCode());
        // 通过 _current_action 显式路由到 ConfigHandler 的时段查询分支，验证其直接复用 rules() 的 fail-closed 策略
        assertEquals(503,assertThrows(ServiceException.class,()->new ConfigHandler(site,mock(PublicCmsService.class)).handle(Map.of("_current_action","config.getTimeSlots"),null)).getCode());
    }
    /**
     * 验证旧版校区接口返回经过媒体白名单与 HTML 脚本剥离后的安全字段投影。
     *
     * <p><b>核心业务逻辑步骤：</b>
     * <ol>
     *   <li>打桩 {@code mapper.campus("default")} 返回包含私有本地路径 {@code "/profile/private.jpg"} 与内联 XSS 脚本 {@code "<script>secret()</script><p>School</p>"} 的原始记录；</li>
     *   <li>调用 {@link CampusHandler#handle} 触发 {@link MiniPublicService#campus(String)} 清洗与 {@link CampusHandler#legacy(Map)} 驼峰映射；</li>
     *   <li>断言 {@code coverImage} 被置为空字符串 {@code ""}（拦截非 {@code public-assets} 资源），且 {@code intro} 仅保留纯文本 {@code "School"}。</li>
     * </ol></p>
     *
     * <p><b>入参与返回值说明：</b>无入参；返回值为 {@code void}。</p>
     * <p><b>事务 / 权限 / 参数校验标注：</b>无 {@code @Transactional}、无权限注解、无 Bean Validation 注解。</p>
     * <p><b>异常与边界处理：</b>验证非白名单路径（如 {@code /profile/...} 私有上传目录）与 {@code <script>} 标签均被彻底剔除而不报错中断正常公开页展示。</p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li><b>上游调用方：</b>JUnit 5 测试引擎；生产等价链路为 {@code POST /api/wx/dispatcher}（{@code campus.summary}/{@code campus.detail}）→ {@link CampusHandler#handle}。</li>
     *   <li><b>内部依赖：</b>{@link MiniPublicService#campus(String)} → {@code PublicContent.media} / {@code PublicContent.text}、{@link CampusHandler#legacy(Map)}。</li>
     *   <li><b>下游交互：</b>调用 Mock {@link MiniPublicMapper#campus(String)}（生产对应表 {@code doupi_recruit_campus}）。</li>
     *   <li><b>返回流向：</b>清洗并兼容转换后的 {@link Map} 返回给调用方并断言 {@code coverImage} 与 {@code intro} 字段值。</li>
     * </ul></p>
     */
    @Test void oldCampusReturnsSafeMediaAndTextProjection() {
        // 构造含 /profile/ 私有路径与 <script> 标签的脏数据，检验公开投影的媒体白名单与文本净化能力
        when(mapper.campus("default")).thenReturn(Map.of("campus_id","default","intro","<script>secret()</script><p>School</p>","cover_image","/profile/private.jpg"));
        var result=(Map<?,?>)new CampusHandler(site).handle(Map.of(),null);
        assertEquals("",result.get("coverImage"));assertEquals("School",result.get("intro"));
    }
}
