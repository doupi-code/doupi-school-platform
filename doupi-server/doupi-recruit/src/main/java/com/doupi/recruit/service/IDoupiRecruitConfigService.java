package com.doupi.recruit.service;

import java.util.List;
import com.doupi.recruit.domain.DoupiRecruitBanner;
import com.doupi.recruit.domain.DoupiRecruitConfig;

/**
 * 招生配置与轮播图服务接口（后端分层：Service）
 * <p>
 * 所属模块：{@code doupi-recruit}（招生与访校预约管理模块）。<br>
 * 核心职责：统一定义招生系统动态键值对配置（如招生日历、预约基础规则 {@code basic_config}、时段配额 {@code time_slots}、
 * 招生主管名单 {@code directors_list} 等）的读取与保存（Upsert）接口，以及招生宣传轮播图（Banner）的增删改查接口。<br>
 * 核心依赖组件：
 * <ul>
 *   <li>{@link DoupiRecruitConfig}：招生键值对配置实体（映射表 {@code doupi_recruit_config}）；</li>
 *   <li>{@link DoupiRecruitBanner}：招生轮播图实体（映射表 {@code doupi_recruit_banner}）；</li>
 *   <li>实现类 {@code DoupiRecruitConfigServiceImpl}（内部依赖 {@code DoupiRecruitConfigMapper}、{@code DoupiRecruitBannerMapper} 与 {@code DateUtils}）。</li>
 * </ul>
 * 业务定位与适用场景：服务于管理后台「招生配置」与「轮播图管理」功能，以及微信网关 {@code BindingHandler} 查询招生主管名单配置。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>管理后台控制器：{@code DoupiRecruitConfigController}（{@code /recruit/config/*} 全量接口）；</li>
 *       <li>微信/Web 网关处理器：{@code BindingHandler}（在 {@code binding.listDirectors} 动作中读取 {@code directors_list} 配置）。</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖（由唯一实现类 {@code DoupiRecruitConfigServiceImpl} 承载）：
 *       {@code DoupiRecruitConfigMapper}、{@code DoupiRecruitBannerMapper}
 *       → 数据表 {@code doupi_recruit_config}、{@code doupi_recruit_banner}。</li>
 * </ul>
 *
 * @author doupi
 */
public interface IDoupiRecruitConfigService 
{
    /**
     * 根据配置键名精确查询招生配置项
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitConfigServiceImpl}）：
     * 直接委托 {@code DoupiRecruitConfigMapper#selectDoupiRecruitConfigByKey(String)} 按 {@code config_key} 查询单条配置记录。
     * 事务与校验说明：无 {@code @Transactional}；控制器 {@code getConfig} 与网关 {@code BindingHandler} 均为只读读取，未加权限或参数校验注解。<br>
     * 异常与边界处理：当 {@code configKey} 为 {@code null} 或未配置时返回 {@code null}（由上游自行判空并做默认值或空串兜底）。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/config/{configKey}}（{@code DoupiRecruitConfigController#getConfig}）、{@code BindingHandler#handle}（动作 {@code binding.listDirectors}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitConfigMapper#selectDoupiRecruitConfigByKey(String)}；</li>
     *   <li>下游交互：查询数据表 {@code doupi_recruit_config}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitConfig} 实体或 {@code null} 至控制器或处理器，用于提取 {@code configValue}。</li>
     * </ul>
     *
     * @param configKey 配置键名（如 {@code "basic_config"}、{@code "time_slots"}、{@code "directors_list"}）
     * @return 匹配的 {@link DoupiRecruitConfig} 配置实体；键不存在时返回 {@code null}
     */
    public DoupiRecruitConfig selectConfigByKey(String configKey);

    /**
     * 保存招生配置项（存在则更新，不存在则新增）
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitConfigServiceImpl}）：
     * <ol>
     *   <li>调用 {@code DoupiRecruitConfigMapper#selectDoupiRecruitConfigByKey(String)} 检查 {@code configKey} 是否已存在；</li>
     *   <li>若不存在则新建 {@link DoupiRecruitConfig} 实体并调用 {@code insertDoupiRecruitConfig} 插入；</li>
     *   <li>若已存在则覆盖其 {@code configValue} 与 {@code remark} 并调用 {@code updateDoupiRecruitConfig} 更新。</li>
     * </ol>
     * 事务与校验说明：实现类未标注 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasPermi('recruit:config:edit')")} 控制；无参数注解校验。<br>
     * 异常与边界处理：高并发首次并发写入同一新 {@code configKey} 时，由于「先查后插」非原子操作，可能触发数据库唯一约束冲突异常；若传入非法空键/空值导致 SQL 缺列，会抛出数据访问异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /recruit/config/save}（{@code DoupiRecruitConfigController#saveConfig}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitConfigMapper#selectDoupiRecruitConfigByKey / insertDoupiRecruitConfig / updateDoupiRecruitConfig}；</li>
     *   <li>下游交互：读写数据表 {@code doupi_recruit_config}；</li>
     *   <li>返回流向：返回受影响行数至控制器 {@code toAjax(int)} 封装为 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param configKey   配置键名（不可为空，对应 {@code doupi_recruit_config.config_key}）
     * @param configValue 配置内容值（通常为字符串或 JSON 序列化字符串，对应 {@code doupi_recruit_config.config_value}）
     * @param remark      配置说明备注（可选，对应 {@code doupi_recruit_config.remark}）
     * @return 受影响行数（新增或更新成功返回 {@code 1}）
     */
    public int saveConfig(String configKey, String configValue, String remark);

    /**
     * 按条件查询招生轮播图列表
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitConfigServiceImpl}）：
     * 委托 {@code DoupiRecruitBannerMapper#selectDoupiRecruitBannerList(DoupiRecruitBanner)} 按标题、状态等过滤条件查询并按 {@code sort_order} 升序返回列表。
     * 事务与校验说明：无 {@code @Transactional}；控制器 {@code listBanner} 未设置权限注解（只读查询）；无参数校验注解。<br>
     * 异常与边界处理：入参字段全空或入参为 {@code null} 时返回全量轮播图列表；无匹配数据时返回空集合 {@code []}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/config/banner/list}（{@code DoupiRecruitConfigController#listBanner}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitBannerMapper#selectDoupiRecruitBannerList(DoupiRecruitBanner)}；</li>
     *   <li>下游交互：查询数据表 {@code doupi_recruit_banner}；</li>
     *   <li>返回流向：返回 {@code List<DoupiRecruitBanner>} 至控制器并包装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param banner 轮播图查询条件实体（支持 {@code title} 模糊匹配与 {@code status} 精确匹配）
     * @return 按 {@code sort_order} 升序排列的 {@link DoupiRecruitBanner} 列表
     */
    public List<DoupiRecruitBanner> selectBannerList(DoupiRecruitBanner banner);

    /**
     * 新增招生轮播图
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitConfigServiceImpl}）：
     * <ol>
     *   <li>调用 {@code DateUtils.getNowDate()} 为 {@code banner} 自动填充 {@code createTime}；</li>
     *   <li>调用 {@code DoupiRecruitBannerMapper#insertDoupiRecruitBanner(DoupiRecruitBanner)} 插入记录并回填自增主键 {@code bannerId}。</li>
     * </ol>
     * 事务与校验说明：无 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasPermi('recruit:config:edit')")} 校验；无参数校验注解。<br>
     * 异常与边界处理：若 {@code banner} 为 {@code null} 将在设置创建时间时抛出 {@link NullPointerException}；必填字段缺失将由数据库层抛异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code POST /recruit/config/banner}（{@code DoupiRecruitConfigController#addBanner}）；</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils#getNowDate()}、{@code DoupiRecruitBannerMapper#insertDoupiRecruitBanner(DoupiRecruitBanner)}；</li>
     *   <li>下游交互：插入数据表 {@code doupi_recruit_banner}；</li>
     *   <li>返回流向：返回插入受影响行数至控制器 {@code toAjax(int)} 封装为 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param banner 待新增的轮播图实体（非空，包含 {@code title}、{@code imageUrl}、{@code linkUrl}、{@code status}、{@code sortOrder} 等）
     * @return 受影响行数（插入成功返回 {@code 1}）
     */
    public int insertBanner(DoupiRecruitBanner banner);

    /**
     * 修改招生轮播图
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitConfigServiceImpl}）：
     * <ol>
     *   <li>调用 {@code DateUtils.getNowDate()} 为 {@code banner} 刷新 {@code updateTime}；</li>
     *   <li>调用 {@code DoupiRecruitBannerMapper#updateDoupiRecruitBanner(DoupiRecruitBanner)} 按主键 {@code bannerId} 动态更新非空字段。</li>
     * </ol>
     * 事务与校验说明：无 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasPermi('recruit:config:edit')")} 校验；无参数校验注解。<br>
     * 异常与边界处理：若 {@code banner} 为 {@code null} 将抛出 {@link NullPointerException}；若 {@code bannerId} 为空或不存在则返回 {@code 0}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /recruit/config/banner}（{@code DoupiRecruitConfigController#editBanner}）；</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils#getNowDate()}、{@code DoupiRecruitBannerMapper#updateDoupiRecruitBanner(DoupiRecruitBanner)}；</li>
     *   <li>下游交互：更新数据表 {@code doupi_recruit_banner}；</li>
     *   <li>返回流向：返回更新受影响行数至控制器 {@code toAjax(int)} 封装为 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param banner 待更新的轮播图实体（非空，必须包含主键 {@code bannerId}）
     * @return 受影响行数（更新成功返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    public int updateBanner(DoupiRecruitBanner banner);

    /**
     * 根据主键 ID 物理删除指定招生轮播图
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitConfigServiceImpl}）：
     * 直接委托 {@code DoupiRecruitBannerMapper#deleteDoupiRecruitBannerById(Long)} 从表中删除指定轮播图。
     * 事务与校验说明：无 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasPermi('recruit:config:edit')")} 校验；无参数校验注解。<br>
     * 异常与边界处理：若 {@code bannerId} 为 {@code null} 或对应记录不存在，受影响行数为 {@code 0}，由控制器转为失败提示。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code DELETE /recruit/config/banner/{bannerId}}（{@code DoupiRecruitConfigController#removeBanner}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitBannerMapper#deleteDoupiRecruitBannerById(Long)}；</li>
     *   <li>下游交互：删除数据表 {@code doupi_recruit_banner} 指定记录；</li>
     *   <li>返回流向：返回受影响行数至控制器 {@code toAjax(int)} 封装为 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param bannerId 待删除轮播图的主键 ID（对应 {@code doupi_recruit_banner.banner_id}）
     * @return 受影响行数（删除成功返回 {@code 1}，未匹配记录返回 {@code 0}）
     */
    public int deleteBannerById(Long bannerId);
}