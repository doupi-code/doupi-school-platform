package com.doupi.recruit.handler;

import java.util.Map;
import com.doupi.common.utils.StringUtils;

/**
 * 微信网关 Action 处理器抽象基类。
 *
 * <p>所属模块：{@code doupi-recruit}（招生与家校预约服务模块）</p>
 * <p>所属分层：组件/其他（网关处理器抽象基类，为各具体 Action 处理器提供通用的请求载荷容错解析能力）</p>
 * <p>核心职责与功能定位：实现 {@link WxActionHandler} 接口契约，封装针对弱类型 JSON 反序列化结果（{@code Map<String, Object>}）
 * 的空值安全、类型兼容提取方法（字符串、长整型、整型），屏蔽不同前端版本传入数字/字符串类型不一致及首尾空白字符带来的解析异常。</p>
 * <p>依赖组件：实现 {@link WxActionHandler} 接口，依赖 {@link com.doupi.common.utils.StringUtils} 进行字符串非空判定，
 * 以及 JDK {@link java.util.Map} 完成键值对读取。</p>
 * <p>业务定位与适用场景：供 {@code com.doupi.recruit.handler.impl} 下所有业务处理器继承复用，用于安全读取小程序端提交的
 * {@code payload} 字段，避免因字段缺失、{@code null} 值或类型漂移导致 {@code ClassCastException} / {@code NumberFormatException}。</p>
 *
 * <p>【调用总览】</p>
 * <ul>
 *   <li>继承子类（业务调用方）：{@code AppointmentAdminListHandler}、{@code AppointmentCreateHandler}、
 *     {@code AppointmentDetailHandler}、{@code AppointmentListHandler}、{@code AppointmentMetaHandler}、
 *     {@code BindingHandler}、{@code CampusHandler}、{@code ConfigHandler}、{@code MessageHandler}、
 *     {@code TeacherStatsHandler}、{@code TeacherVerifyHandler}、{@code UserProfileHandler}，
 *     以及边界单元测试类 {@code com.doupi.recruit.controller.MiniGatewayBoundaryTest}。</li>
 *   <li>上游入口与接口契约：实现 {@link WxActionHandler}，由 {@link com.doupi.recruit.controller.DoupiWxDispatcherController}
 *     经 {@link WxActionHandlerRegistry} 路由分发至具体子类执行。</li>
 *   <li>下游依赖：{@link com.doupi.common.utils.StringUtils#isNotEmpty(String)} 校验有效非空字符串，不直接访问数据库或外部服务。</li>
 * </ul>
 *
 * @author doupi
 */
public abstract class AbstractWxActionHandler implements WxActionHandler
{
    /**
     * 从请求载荷 Map 中安全提取指定键的字符串值（支持自定义默认值）。
     *
     * <p>核心逻辑：依次校验容器非空、键存在且对应值非 {@code null}；满足条件时通过 {@code String.valueOf} 转换为字符串并去除首尾空白，
     * 任一条件不满足则返回调用方提供的默认值。</p>
     * <p>事务与校验说明：纯内存辅助方法，不涉及 {@code @Transactional}、{@code @PreAuthorize} 或 {@code @Validated}。</p>
     * <p>边界与异常说明：
     * <ul>
     *   <li>{@code map == null}、{@code key == null} 或值对象为 {@code null} 时安全返回 {@code defaultVal}，不抛出 {@code NullPointerException}；</li>
     *   <li>若传入值本身为空白字符串（如 {@code "   "}），经 {@code trim()} 后返回空串 {@code ""}（不会回退为 {@code defaultVal}）；</li>
     *   <li>数值、布尔等非字符串 JSON 类型将被安全转为文本表示，避免直接强制类型转换抛出 {@code ClassCastException}。</li>
     * </ul>
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController}（{@code POST /api/wx/dispatcher}、{@code POST /api/v1/wx/dispatcher}）
     *     路由至各子类 {@code handle()} 后直接调用（如 {@code AppointmentCreateHandler}、{@code BindingHandler}、{@code UserProfileHandler}），
     *     以及本类重载方法 {@link #getSafeString(Map, String)}。</li>
     *   <li>内部依赖：调用 JDK {@link String#valueOf(Object)} 与 {@link String#trim()}。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：返回清洗后的字符串给子类组装查询条件、实体字段或下游 Service 入参。</li>
     * </ul>
     *
     * @param map 请求载荷键值对容器（通常为网关控制器清洗后的 {@code payload}，允许为 {@code null}）
     * @param key 目标字段名（需与前端约定字段名一致）
     * @param defaultVal 键不存在或值为 {@code null} 时的兜底默认值（允许为 {@code null}）
     * @return 清洗首尾空格后的字段字符串；若容器为空、键缺失或值为 {@code null} 则返回 {@code defaultVal}
     */
    protected String getSafeString(Map<String, Object> map, String key, String defaultVal)
    {
        // 统一拦截空 Map、缺失键与显式传 null 的场景，防止 String.valueOf(null) 生成字面量 "null"
        if (map == null || !map.containsKey(key) || map.get(key) == null)
        {
            return defaultVal;
        }
        // 使用 String.valueOf 兼容前端把数字/布尔等类型与字符串混传的情况，并 trim 消除输入首尾空白
        return String.valueOf(map.get(key)).trim();
    }

    /**
     * 从请求载荷 Map 中安全提取指定键的字符串值（无值时默认返回 {@code null}）。
     *
     * <p>核心逻辑：直接委托三参重载方法 {@link #getSafeString(Map, String, String)}，并将默认值固定为 {@code null}。</p>
     * <p>事务与校验说明：纯内存辅助方法，不涉及事务、权限或参数校验注解。</p>
     * <p>边界与异常说明：与 {@link #getSafeString(Map, String, String)} 一致，容器为空、键缺失或值为 {@code null} 时返回 {@code null}；不抛出异常。</p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：各业务处理器子类（如 {@code AppointmentAdminListHandler}、{@code AppointmentCreateHandler}、
     *     {@code AppointmentDetailHandler}、{@code AppointmentListHandler}、{@code BindingHandler}、{@code MessageHandler}、
     *     {@code TeacherVerifyHandler}）及本类 {@link #getSafeLong(Map, String)}、{@link #getSafeInteger(Map, String, Integer)}。</li>
     *   <li>内部依赖：本类 {@link #getSafeString(Map, String, String)}。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：返回字符串或 {@code null} 给业务处理器或本类数值解析方法继续处理。</li>
     * </ul>
     *
     * @param map 请求载荷键值对容器（允许为 {@code null}）
     * @param key 目标字段名
     * @return 清洗后的字段字符串；键不存在或值为 {@code null} 时返回 {@code null}
     */
    protected String getSafeString(Map<String, Object> map, String key)
    {
        return getSafeString(map, key, null);
    }

    /**
     * 从请求载荷 Map 中安全提取并解析长整型（{@link Long}）字段值。
     *
     * <p>核心逻辑：先通过 {@link #getSafeString(Map, String)} 获取去空白字符串，在非空串前提下调用 {@link Long#valueOf(String)} 解析；
     * 若解析失败（如非数字字符串或超出 {@code Long} 范围）则静默忽略异常并返回 {@code null}。</p>
     * <p>事务与校验说明：纯内存辅助方法，不涉及事务、权限或参数校验注解。</p>
     * <p>边界与异常说明：
     * <ul>
     *   <li>{@code map} 为空、键缺失、值为 {@code null} 或空串时均返回 {@code null}；</li>
     *   <li>格式非法（如 {@code "abc"}、小数 {@code "12.5"}）时捕获 {@code Exception} 后降级返回 {@code null}，由调用方决定是否校验报错。</li>
     * </ul>
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：供继承本抽象基类的业务处理器子类按需调用。</li>
     *   <li>内部依赖：本类 {@link #getSafeString(Map, String)}、{@link StringUtils#isNotEmpty(String)} 及 {@link Long#valueOf(String)}。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：返回解析后的 {@link Long} 标识或数值给子类使用（无效时返回 {@code null}）。</li>
     * </ul>
     *
     * @param map 请求载荷键值对容器（允许为 {@code null}）
     * @param key 目标长整型字段名
     * @return 成功解析的 {@link Long} 值；缺失、空串或格式非法时返回 {@code null}
     */
    protected Long getSafeLong(Map<String, Object> map, String key)
    {
        String val = getSafeString(map, key);
        if (StringUtils.isNotEmpty(val))
        {
            try
            {
                return Long.valueOf(val);
            }
            // 兼容旧版小程序可能传入非标准占位字符串（如 "undefined"/"null"/空串），静默回退为 null 交由上层业务判定
            catch (Exception ignored) {}
        }
        return null;
    }

    /**
     * 从请求载荷 Map 中安全提取并解析整型（{@link Integer}）字段值（支持自定义默认值）。
     *
     * <p>核心逻辑：先通过 {@link #getSafeString(Map, String)} 获取去空白字符串，若非空则尝试调用 {@link Integer#valueOf(String)} 转换；
     * 缺失、空串或格式转换异常时统一回退为 {@code defaultVal}。</p>
     * <p>事务与校验说明：纯内存辅助方法，不涉及事务、权限或参数校验注解。</p>
     * <p>边界与异常说明：
     * <ul>
     *   <li>{@code map} 为空、键缺失、值为 {@code null} 或空串时返回 {@code defaultVal}；</li>
     *   <li>传入非整数文本或越界数值时捕获 {@code Exception} 并静默返回 {@code defaultVal}（例如分页参数回退默认页码/页大小）。</li>
     * </ul>
     * </p>
     *
     * <p>【调用链路】</p>
     * <ul>
     *   <li>上游调用方：供继承本抽象基类的业务处理器子类按需调用（适用于分页参数、状态码等整型字段安全提取）。</li>
     *   <li>内部依赖：本类 {@link #getSafeString(Map, String)}、{@link StringUtils#isNotEmpty(String)} 及 {@link Integer#valueOf(String)}。</li>
     *   <li>下游交互：无数据表及外部服务交互。</li>
     *   <li>返回流向：返回解析后的 {@link Integer} 或兜底默认值 {@code defaultVal} 给子类组装分页或查询参数。</li>
     * </ul>
     *
     * @param map 请求载荷键值对容器（允许为 {@code null}）
     * @param key 目标整型字段名
     * @param defaultVal 缺失、空串或解析失败时返回的默认值（允许为 {@code null}）
     * @return 成功解析的 {@link Integer} 值，或在无法解析时返回 {@code defaultVal}
     */
    protected Integer getSafeInteger(Map<String, Object> map, String key, Integer defaultVal)
    {
        String val = getSafeString(map, key);
        if (StringUtils.isNotEmpty(val))
        {
            try
            {
                return Integer.valueOf(val);
            }
            // 非法数值输入不直接抛 500，静默降级为默认值以保持网关分页及可选参数兼容
            catch (Exception ignored) {}
        }
        return defaultVal;
    }
}
