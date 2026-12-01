package com.doupi.recruit.mapper;
import java.util.*;
import org.apache.ibatis.annotations.Param;

/**
 * 小程序及门户公开招生基础数据 Mapper 接口
 *
 * <p><b>所属模块：</b>{@code doupi-recruit}（招生与家校预约模块）<br>
 * <b>所属分层：</b>{@code Mapper}（MyBatis 数据访问层接口，对应 XML 映射文件 {@code mapper/recruit/MiniPublicMapper.xml}）</p>
 *
 * <p><b>核心职责与整体功能定位：</b>
 * 为小程序公开门户及访校预约前置校验提供纯只读的 MySQL 基础配置与展示数据查询能力，涵盖：
 * <ul>
 *   <li>已启用招生横幅（Banner）列表查询；</li>
 *   <li>招生/预约业务键值对配置（如 {@code basic_config}、{@code time_slots}）读取；</li>
 *   <li>已发布（{@code published = 1}）校区列表与单个校区详情查询（含东八区格式化更新时间）。</li>
 * </ul></p>
 *
 * <p><b>核心依赖组件与第三方库：</b>
 * <ul>
 *   <li>MyBatis 3（{@link Param} 参数绑定与 {@code MiniPublicMapper.xml} 动态/SQL 片段映射）；</li>
 *   <li>MySQL 8.4（表 {@code doupi_recruit_banner}、{@code doupi_recruit_config}、{@code doupi_recruit_campus}，以及 {@code DATE_FORMAT} 时间格式化）。</li>
 * </ul></p>
 *
 * <p><b>业务定位与适用场景：</b>
 * 作为公开读模型的数据访问入口，仅暴露已发布且对外可见的门户投影字段，避免将后台敏感或未发布草稿数据透出到匿名客户端；
 * 同时为员工生成招生邀请码与访客提交预约提供权威的校区有效性与预约规则数据源。</p>
 *
 * <p><b>【调用总览】</b>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code MiniPublicService}（{@code banners()}、{@code rules()}、{@code campuses()}、{@code campus(String)}）；</li>
 *       <li>间接上游控制器与处理器：{@code MiniPublicController}（{@code GET /api/v1/public/campuses}、{@code GET /api/v1/public/campuses/{id}}、{@code GET /api/v1/public/appointment-rules}）、{@code RecruitInvitationService#rotate}（{@code POST /api/v1/staff/appointment-invitation}）、{@code VisitorAppointmentService#create}（{@code POST /api/v1/public/appointments}），以及微信/Web 网关处理器 {@code ConfigHandler}、{@code CampusHandler}、{@code AppointmentMetaHandler}（经 {@code DoupiWxDispatcherController}）；</li>
 *       <li>单元测试：{@code LegacyPublicProjectionTest}（通过 Mockito 模拟本接口）。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖：</b>{@code MiniPublicMapper.xml} 中的同名 {@code <select>} 语句及 {@code <sql id="publicCampus">} 字段片段，只读查询 MySQL 表 {@code doupi_recruit_banner}、{@code doupi_recruit_config}、{@code doupi_recruit_campus}。</li>
 * </ul></p>
 */
public interface MiniPublicMapper {
    /**
     * 查询所有已启用的公开招生横幅列表
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 从 {@code doupi_recruit_banner} 表筛选 {@code status = 'active'} 的记录，仅投影 {@code banner_id}、{@code title}、{@code image_url} 三个公开字段，
     * 并按 {@code sort_order} 升序、{@code banner_id} 升序排列返回。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（Mapper 层只读查询，无 {@code @Transactional}）。</li>
     *   <li>权限校验：Mapper 层无 {@code @PreAuthorize}/{@code @Anonymous} 注解；本查询面向公开门户，仅通过 SQL 固定条件 {@code status='active'} 隔离未启用数据。</li>
     *   <li>参数校验：无入参，不涉及 {@code @Validated}/{@code @Valid}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当无启用状态的横幅时，MyBatis 返回空列表 {@code []}（不为 {@code null}）；</li>
     *   <li>数据库连通异常或表结构不匹配时抛出 Spring {@code DataAccessException}，由上层网关或控制器统一捕获并返回 503。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：{@code DoupiWxDispatcherController}（{@code POST /api/wx/dispatcher} / {@code POST /api/v1/wx/dispatcher}，action={@code config.listBanner}）→ {@code ConfigHandler#handle} → {@code MiniPublicService#banners()} → 本方法。</li>
     *   <li>内部依赖：关联 {@code MiniPublicMapper.xml} 中 {@code <select id="banners" resultType="map">}。</li>
     *   <li>下游交互：只读查询数据库表 {@code doupi_recruit_banner}。</li>
     *   <li>返回流向：返回结果由 {@code MiniPublicService#banners()} 将 {@code banner_id} 转为字符串并将 {@code image_url} 经 {@code PublicContent.media} 清洗后返回给前端展示。</li>
     * </ul></p>
     *
     * @return 启用中的横幅列表，每行 {@code Map} 包含 {@code banner_id}（BIGINT/Long）、{@code title}（String）、{@code image_url}（String）；无记录时返回空列表
     */
    // 只读门户横幅投影，避免暴露创建人、备注等后台管理字段
    List<Map<String,Object>> banners();

    /**
     * 根据配置键名查询招生系统配置值
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 按精确键名 {@code config_key = #{key}} 查询 {@code doupi_recruit_config} 表中的 {@code config_value} 字符串（通常为 JSON 文本，如 {@code basic_config} 或 {@code time_slots}）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读单行查询）。</li>
     *   <li>权限校验：Mapper 层无注解；用于公开预约规则展示及服务端预约校验读取。</li>
     *   <li>参数校验：Mapper 层无校验注解；{@code key} 由调用方 {@code MiniPublicService#rules()} 传入固定常量 {@code "basic_config"} 与 {@code "time_slots"}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当对应 {@code key} 不存在或 {@code key} 为 {@code null} 时返回 {@code null}；</li>
     *   <li>上层 {@code AppointmentRules.parse(...)} 对缺失或非法 JSON 采用 fail-closed 策略，直接抛出 HTTP 503 {@code ServiceException}，绝不伪造默认名额。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code MiniPublicController#rules()}（{@code GET /api/v1/public/appointment-rules}）→ {@code MiniPublicService#rules()} → 本方法；</li>
     *       <li>{@code MiniPublicController#create}（{@code POST /api/v1/public/appointments}）→ {@code VisitorAppointmentService#create} → {@code MiniPublicService#rules()} → 本方法；</li>
     *       <li>{@code DoupiWxDispatcherController}（action={@code appointment.meta}/{@code config.getTimeSlots}/{@code config.getBasicConfig}）→ {@code AppointmentMetaHandler} / {@code ConfigHandler} → {@code MiniPublicService#rules()} → 本方法；</li>
     *       <li>单元测试 {@code LegacyPublicProjectionTest}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 {@code MiniPublicMapper.xml} 中 {@code <select id="config" resultType="string">}。</li>
     *   <li>下游交互：只读查询数据库表 {@code doupi_recruit_config}。</li>
     *   <li>返回流向：配置原始字符串返回给 {@code MiniPublicService#rules()} 交由 {@code AppointmentRules.parse} 解析为强类型预约规则对象。</li>
     * </ul></p>
     *
     * @param key 配置项唯一键名（如 {@code "basic_config"}、{@code "time_slots"}），使用 {@code #{key}} 预编译绑定防止 SQL 注入
     * @return 对应的 {@code config_value} 字符串内容；未找到配置行或配置值为 {@code NULL} 时返回 {@code null}
     */
    String config(@Param("key") String key);

    /**
     * 查询所有已对外发布的校区公开摘要列表
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 从 {@code doupi_recruit_campus} 表筛选 {@code published = 1} 的已发布校区，复用 XML 片段 {@code publicCampus} 投影公开摘要字段
     * （{@code campus_id}、{@code campus_name}、{@code title}、{@code summary}、{@code address}、{@code contact_phone}、{@code cover_image} 及按 {@code +08:00} 格式化的 {@code update_time}），
     * 按 {@code sort_order} 升序、{@code campus_id} 升序输出。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读列表查询）。</li>
     *   <li>权限校验：Mapper 层无注解；SQL 内固定过滤 {@code published = 1}，未发布校区不会进入返回集。</li>
     *   <li>参数校验：无入参。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>无已发布校区时返回空列表 {@code []}；</li>
     *   <li>注意：{@code update_time} 在 SQL 中显式按东八区 {@code +08:00} ISO-8601 格式输出，满足展示时区约定。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code MiniPublicController#campuses()}（{@code GET /api/v1/public/campuses}）→ {@code MiniPublicService#campuses()} → 本方法；</li>
     *       <li>{@code DoupiWxDispatcherController}（action={@code appointment.meta}/{@code config.getCampusList}/{@code about.summary}）→ {@code AppointmentMetaHandler} / {@code ConfigHandler} → {@code MiniPublicService#campuses()} → 本方法；</li>
     *       <li>单元测试 {@code LegacyPublicProjectionTest}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 {@code MiniPublicMapper.xml} 中 {@code <select id="campuses">} 与 {@code <sql id="publicCampus">}。</li>
     *   <li>下游交互：只读查询数据库表 {@code doupi_recruit_campus}。</li>
     *   <li>返回流向：返回列表经 {@code MiniPublicService#clean(Map)} 执行 ID 转字符串、媒体地址与纯文本清洗后包装为 {@code items} 返回给客户端。</li>
     * </ul></p>
     *
     * @return 已发布校区的公开摘要 {@code Map} 列表；无已发布校区时返回空列表
     */
    // 列表查询仅投影 publicCampus 摘要字段，避免把大字段 intro 等详情数据带入列表载荷
    List<Map<String,Object>> campuses();

    /**
     * 按校区标识查询单个已发布校区的完整公开详情
     *
     * <p><b>核心业务逻辑步骤：</b>
     * 根据主键 {@code campus_id = #{id}} 且 {@code published = 1} 查询 {@code doupi_recruit_campus}，
     * 在 {@code publicCampus} 摘要字段基础上额外投影 {@code intro}（校区详细介绍）与 {@code latitude}/{@code longitude}（经纬度坐标）。</p>
     *
     * <p><b>事务 / 权限 / 参数校验标注：</b>
     * <ul>
     *   <li>事务：不涉及事务（只读单行查询）。</li>
     *   <li>权限校验：Mapper 层无注解；SQL 强制校验 {@code published = 1} 防止未上线校区被越权探测。</li>
     *   <li>参数校验：Mapper 层无注解；上层 {@code MiniPublicService#campus(String)} 先校验 {@code id} 符合 {@code [A-Za-z0-9_-]{1,32}}。</li>
     * </ul></p>
     *
     * <p><b>边界与异常处理：</b>
     * <ul>
     *   <li>当 {@code id} 不存在、为 {@code null} 或对应校区尚未发布（{@code published != 1}）时返回 {@code null}；</li>
     *   <li>上层 {@code MiniPublicService#campus(String)} 收到 {@code null} 或空 Map 后统一抛出 HTTP 404 {@code ServiceException("校区不存在")}。</li>
     * </ul></p>
     *
     * <p><b>【调用链路】</b>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code MiniPublicController#campus(String)}（{@code GET /api/v1/public/campuses/{id}}）→ {@code MiniPublicService#campus(String)} → 本方法；</li>
     *       <li>{@code MiniPublicController#invitation}（{@code POST /api/v1/staff/appointment-invitation}）→ {@code RecruitInvitationService#rotate} → {@code MiniPublicService#campus(String)} → 本方法；</li>
     *       <li>{@code DoupiWxDispatcherController}（action={@code campus.summary}/{@code campus.detail}/{@code campus.adminDetail}/{@code about.summary}）→ {@code CampusHandler} / {@code ConfigHandler} → {@code MiniPublicService#campus(String)} → 本方法；</li>
     *       <li>单元测试 {@code LegacyPublicProjectionTest}。</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：关联 {@code MiniPublicMapper.xml} 中 {@code <select id="campus">} 与 {@code <sql id="publicCampus">}。</li>
     *   <li>下游交互：只读查询数据库表 {@code doupi_recruit_campus}。</li>
     *   <li>返回流向：返回单行详情 {@code Map} 给 {@code MiniPublicService#campus(String)} 清洗后输出至接口响应，或用于 {@code RecruitInvitationService#rotate} 验证校区已发布。</li>
     * </ul></p>
     *
     * @param id 目标校区编码标识（如 {@code "main"}），非空且应符合 {@code [A-Za-z0-9_-]{1,32}}
     * @return 包含公开详情与经纬度的校区 {@code Map}；校区不存在或未发布时返回 {@code null}
     */
    Map<String,Object> campus(@Param("id") String id);
}
