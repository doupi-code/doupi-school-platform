package com.doupi.recruit.mapper;

import java.util.List;
import com.doupi.recruit.domain.DoupiRecruitBanner;

/**
 * 招生轮播图 Mapper 数据访问接口（绑定 XML：{@code DoupiRecruitBannerMapper.xml}）
 * <p>
 * 所属分层：Mapper（持久层 / MyBatis 数据访问映射接口）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>负责招生宣传轮播图配置表 {@code doupi_recruit_banner} 的持久化增删改查映射，包括按主键单条查询、按标题与启用状态过滤的有序列表查询、新增（自增主键回填）、选择性字段更新及按主键物理删除。</li>
 *     <li>向上层招生配置服务屏蔽底层 MyBatis 动态 SQL 与 {@code DoupiRecruitBannerResult} 列字段映射细节。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>MyBatis 映射引擎：关联命名空间 {@code com.doupi.recruit.mapper.DoupiRecruitBannerMapper} 下的 XML SQL 定义。</li>
 *     <li>{@link DoupiRecruitBanner}：轮播图实体对象，承载查询条件及标题、图片 URL、跳转链接、状态、排序号等持久化属性。</li>
 *     <li>{@link List}：JDK 列表集合，用于返回按 {@code sort_order ASC} 排序后的轮播图记录集合。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>服务于管理后台「招生配置 - 轮播图管理」对首页宣传 Banner 的增删改查及展示排序维护。</li>
 *     <li>注：小程序公共端拉取已上架轮播图已由 {@code MiniPublicService} 经 {@code MiniPublicMapper} 查询，本接口主要服务后台管理模块。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>直接调用方：{@code DoupiRecruitConfigServiceImpl}（{@code IDoupiRecruitConfigService} 实现类）。</li>
 *             <li>间接上游入口：{@code DoupiRecruitConfigController}（{@code GET /recruit/config/banner/list}、{@code POST /recruit/config/banner}、{@code PUT /recruit/config/banner}、{@code DELETE /recruit/config/banner/{bannerId}}）。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与数据表：
 *         <ul>
 *             <li>XML 映射文件：{@code resources/mapper/recruit/DoupiRecruitBannerMapper.xml}。</li>
 *             <li>底层数据库表：{@code doupi_recruit_banner}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public interface DoupiRecruitBannerMapper 
{
    /**
     * 根据轮播图主键 ID 查询单条轮播图详情
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>通过预编译参数 {@code #{bannerId}} 精确匹配 {@code doupi_recruit_banner.banner_id}；</li>
     *     <li>引用 {@code selectDoupiRecruitBannerVo} 查询全字段并由 {@code DoupiRecruitBannerResult} 封装为 {@link DoupiRecruitBanner}。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code bannerId} 为 {@code null} 或不存在对应记录，则返回 {@code null}；当前 {@code DoupiRecruitConfigServiceImpl} 暂未暴露调用该单条查询方法，保留于 Mapper 层供扩展使用。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：当前暂无活跃上游调用方（{@code DoupiRecruitConfigServiceImpl} 未直接调用，作为 Mapper XML 标准单条查询方法保留）。</li>
     *     <li>内部依赖：{@code DoupiRecruitBannerMapper.xml#selectDoupiRecruitBannerById}（引用 {@code selectDoupiRecruitBannerVo} 与 {@code DoupiRecruitBannerResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_banner}。</li>
     *     <li>返回流向：返回 {@link DoupiRecruitBanner} 实体对象（无匹配时返回 {@code null}）。</li>
     * </ul>
     *
     * @param bannerId 轮播图主键 ID，对应表字段 {@code doupi_recruit_banner.banner_id}
     * @return 匹配的 {@link DoupiRecruitBanner} 实体对象；未找到记录时返回 {@code null}
     */
    public DoupiRecruitBanner selectDoupiRecruitBannerById(Long bannerId);

    /**
     * 按条件查询招生轮播图列表（按排序号升序）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>当 {@code banner} 中的 {@code title} 非空时拼接模糊匹配 {@code title like concat('%', #{title}, '%')}；</li>
     *     <li>当 {@code status} 非空时拼接精确匹配 {@code status = #{status}}（如 {@code active}/{@code inactive}）；</li>
     *     <li>固定按 {@code sort_order ASC} 升序排列返回全部匹配结果。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若传入空实体 {@code new DoupiRecruitBanner()} 或筛选属性全空，则返回全表轮播图列表；当 {@code banner} 为 {@code null} 时，MyBatis 会尝试从 {@code null} 读取 {@code title}/{@code status} 触发空参数异常；无匹配数据时返回空 {@link List}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigController#listBanner}（{@code GET /recruit/config/banner/list}）→ {@code DoupiRecruitConfigServiceImpl#selectBannerList(DoupiRecruitBanner)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitBannerMapper.xml#selectDoupiRecruitBannerList}（引用 {@code selectDoupiRecruitBannerVo} 与 {@code DoupiRecruitBannerResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_banner}。</li>
     *     <li>返回流向：返回按展示顺序排列的 {@code List<DoupiRecruitBanner>} 至服务层及控制器，封装为 {@code AjaxResult} 响应给前端。</li>
     * </ul>
     *
     * @param banner 轮播图筛选条件实体（通常由 Spring MVC 绑定 Query 参数传入，不宜为 {@code null}），支持 {@code title}（模糊）与 {@code status}（精确）
     * @return 按 {@code sort_order} 升序排列的 {@link DoupiRecruitBanner} 列表；无记录时返回空集合
     */
    public List<DoupiRecruitBanner> selectDoupiRecruitBannerList(DoupiRecruitBanner banner);

    /**
     * 新增招生轮播图记录
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>动态校验 {@code title}、{@code imageUrl}（非空串）及 {@code linkUrl}、{@code status}、{@code sortOrder}（非 {@code null}）并拼接 {@code INSERT} 列与值；</li>
     *     <li>强制将 {@code create_time} 赋值为数据库 {@code sysdate()}（注：上游 Service 亦设置了 Java 侧 {@code createTime}，实际入库以 XML 的 {@code sysdate()} 为准）；</li>
     *     <li>通过 {@code useGeneratedKeys="true" keyProperty="bannerId"} 将数据库自增主键回填至 {@code banner.bannerId}。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游 {@code DoupiRecruitConfigController#addBanner} 校验 {@code recruit:config:edit} 权限并记录操作日志。<br>
     * 边界与异常处理：若数据库定义 {@code title} 或 {@code image_url} 为 {@code NOT NULL} 且入参缺失，动态 SQL 跳过该列后会抛出 {@code DataIntegrityViolationException}；入参为 {@code null} 将导致参数绑定异常。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigController#addBanner}（{@code POST /recruit/config/banner}）→ {@code DoupiRecruitConfigServiceImpl#insertBanner(DoupiRecruitBanner)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitBannerMapper.xml#insertDoupiRecruitBanner}。</li>
     *     <li>下游交互：向数据库表 {@code doupi_recruit_banner} 插入一条新记录。</li>
     *     <li>返回流向：返回插入受影响行数 {@code int} 至 {@code DoupiRecruitConfigServiceImpl#insertBanner}，再由 Controller 通过 {@code toAjax} 返回 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param banner 待新增的轮播图实体对象（不可为 {@code null}），需提供标题 {@code title}、图片地址 {@code imageUrl} 等核心信息
     * @return 数据库受影响行数（{@code 1} 表示新增成功）
     */
    public int insertDoupiRecruitBanner(DoupiRecruitBanner banner);

    /**
     * 按主键选择性修改招生轮播图信息
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>按非空规则动态更新 {@code title}、{@code image_url}（非空串）及 {@code link_url}、{@code status}、{@code sort_order}（非 {@code null}）；</li>
     *     <li>自动将 {@code update_time} 刷新为数据库当前时间 {@code sysdate()}；</li>
     *     <li>以 {@code where banner_id = #{bannerId}} 定位待更新记录。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 权限由 {@code DoupiRecruitConfigController#editBanner} 的 {@code @PreAuthorize("@ss.hasPermi('recruit:config:edit')")} 拦截。<br>
     * 边界与异常处理：若 {@code banner.bannerId} 为 {@code null} 或表中不存在该主键，SQL 仍会合法执行（{@code update_time = sysdate()} 保证 {@code SET} 子句非空）但影响 {@code 0} 行，上层 {@code toAjax(0)} 将向前端返回失败提示。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigController#editBanner}（{@code PUT /recruit/config/banner}）→ {@code DoupiRecruitConfigServiceImpl#updateBanner(DoupiRecruitBanner)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitBannerMapper.xml#updateDoupiRecruitBanner}。</li>
     *     <li>下游交互：更新数据库表 {@code doupi_recruit_banner} 指定主键行。</li>
     *     <li>返回流向：返回更新受影响行数 {@code int} 至服务层与控制器封装为 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param banner 轮播图更新实体（不可为 {@code null}），必须携带目标主键 {@code bannerId}
     * @return 数据库受影响行数（{@code 1} 表示更新成功，{@code 0} 表示目标记录不存在）
     */
    public int updateDoupiRecruitBanner(DoupiRecruitBanner banner);

    /**
     * 根据主键 ID 物理删除招生轮播图
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>执行 {@code delete from doupi_recruit_banner where banner_id = #{bannerId}} 完成单条记录物理删除。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 权限由 {@code DoupiRecruitConfigController#removeBanner} 校验 {@code recruit:config:edit}。<br>
     * 边界与异常处理：若 {@code bannerId} 为 {@code null} 或库中无匹配主键，返回 {@code 0}，上层 {@code toAjax(0)} 返回操作失败。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitConfigController#removeBanner}（{@code DELETE /recruit/config/banner/{bannerId}}）→ {@code DoupiRecruitConfigServiceImpl#deleteBannerById(Long)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitBannerMapper.xml#deleteDoupiRecruitBannerById}。</li>
     *     <li>下游交互：从数据库表 {@code doupi_recruit_banner} 删除指定行。</li>
     *     <li>返回流向：返回删除受影响行数 {@code int} 至服务层与控制器封装响应。</li>
     * </ul>
     *
     * @param bannerId 待删除轮播图的主键 ID，对应表字段 {@code doupi_recruit_banner.banner_id}
     * @return 数据库受影响行数（{@code 1} 表示删除成功，{@code 0} 表示记录不存在）
     */
    public int deleteDoupiRecruitBannerById(Long bannerId);
}
