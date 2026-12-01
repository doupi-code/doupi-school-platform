package com.doupi.recruit.service;

import java.util.List;
import com.doupi.recruit.domain.DoupiRecruitCampus;

/**
 * 校区信息服务接口（后端分层：Service）
 * <p>
 * 所属模块：{@code doupi-recruit}（招生与访校预约管理模块）。<br>
 * 核心职责：定义后台校区基础资料（校区名称、标题、简介、图文介绍、地址、经纬度、联系电话、学校性质、学段、
 * 封面图、发布状态及排序权重）的查询、新增、更新与删除业务契约。<br>
 * 核心依赖组件：
 * <ul>
 *   <li>{@link DoupiRecruitCampus}：校区信息领域实体（映射数据表 {@code doupi_recruit_campus}）；</li>
 *   <li>实现类 {@code DoupiRecruitCampusServiceImpl}（内部依赖 {@code DoupiRecruitCampusMapper} 与 {@code DateUtils}）。</li>
 * </ul>
 * 业务定位与适用场景：服务于管理后台「校区信息管理」页面的校区列表展示、默认/指定校区详情回显及校区内容编辑维护。
 * （注：小程序端公开校区浏览走 {@link MiniPublicService#campuses()} / {@link MiniPublicService#campus(String)} 只读白名单投影路径。）
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：{@code DoupiRecruitCampusController}（{@code /recruit/campus/list}、{@code /recruit/campus}、{@code /recruit/campus/{campusId}} 等接口）；</li>
 *   <li>下游依赖（由唯一实现类 {@code DoupiRecruitCampusServiceImpl} 承载）：
 *       {@code DoupiRecruitCampusMapper} → 数据表 {@code doupi_recruit_campus}。</li>
 * </ul>
 *
 * @author doupi
 */
public interface IDoupiRecruitCampusService 
{
    /**
     * 根据校区主键 ID 查询单个校区详细信息
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitCampusServiceImpl}）：
     * 直接委托 {@code DoupiRecruitCampusMapper#selectDoupiRecruitCampusById(String)} 按主键 {@code campus_id} 查询单条校区完整记录。
     * 事务与校验说明：无 {@code @Transactional}；无权限或参数校验注解（控制器 {@code getInfo} 亦未设置 {@code @PreAuthorize}，默认空 ID 回退为 {@code "default"}）。<br>
     * 异常与边界处理：当 {@code campusId} 为 {@code null} 或在表中不存在时返回 {@code null}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/campus} / {@code GET /recruit/campus/{campusId}}（{@code DoupiRecruitCampusController#getInfo}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitCampusMapper#selectDoupiRecruitCampusById(String)}；</li>
     *   <li>下游交互：查询数据表 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitCampus} 至 {@code DoupiRecruitCampusController#getInfo}，封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param campusId 校区主键 ID（字符串编码，如 {@code "default"}，对应表 {@code doupi_recruit_campus.campus_id}）
     * @return 匹配的 {@link DoupiRecruitCampus} 实体对象；记录不存在时返回 {@code null}
     */
    public DoupiRecruitCampus selectDoupiRecruitCampusById(String campusId);

    /**
     * 按条件查询校区信息列表
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitCampusServiceImpl}）：
     * 直接委托 {@code DoupiRecruitCampusMapper#selectDoupiRecruitCampusList(DoupiRecruitCampus)}，
     * 按传入条件过滤并依 {@code sort_order} 升序返回校区列表。
     * 事务与校验说明：无 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:campus:list,recruit:campus:edit')")} 控制；无参数校验注解。<br>
     * 异常与边界处理：当筛选实体字段为空或为新空对象时返回全量校区列表；无匹配数据时返回空集合 {@code []}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/campus/list}（{@code DoupiRecruitCampusController#list}）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitCampusMapper#selectDoupiRecruitCampusList(DoupiRecruitCampus)}；</li>
     *   <li>下游交互：查询数据表 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回 {@code List<DoupiRecruitCampus>} 至控制器并封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param campus 校区查询条件实体（支持按校区名称、发布状态等字段过滤，可传入空条件对象查询全量）
     * @return 按排序号升序排列的 {@link DoupiRecruitCampus} 列表
     */
    public List<DoupiRecruitCampus> selectDoupiRecruitCampusList(DoupiRecruitCampus campus);

    /**
     * 新增校区信息
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitCampusServiceImpl}）：
     * <ol>
     *   <li>为入参 {@code campus} 自动填充当前系统时间至 {@code createTime}；</li>
     *   <li>调用 {@code DoupiRecruitCampusMapper#insertDoupiRecruitCampus(DoupiRecruitCampus)} 持久化写入新校区记录。</li>
     * </ol>
     * 事务与校验说明：无 {@code @Transactional}；接口层面无权限/参数校验注解。<br>
     * 异常与边界处理：若 {@code campus} 为 {@code null} 将在设置创建时间时抛出 {@link NullPointerException}；若主键 {@code campusId} 重复或必填列缺失将抛出数据库访问异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：接口契约方法（当前 {@code DoupiRecruitCampusController} 仅暴露列表、详情与编辑入口，预留供后续扩充新增接口使用）；</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils#getNowDate()}、{@code DoupiRecruitCampusMapper#insertDoupiRecruitCampus(DoupiRecruitCampus)}；</li>
     *   <li>下游交互：插入数据表 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回数据库插入受影响行数（通常为 {@code 1}）。</li>
     * </ul>
     *
     * @param campus 待新增的校区信息实体（非空，需设置主键 {@code campusId} 及基础属性）
     * @return 受影响行数（成功写入返回 {@code 1}）
     */
    public int insertDoupiRecruitCampus(DoupiRecruitCampus campus);

    /**
     * 修改校区信息
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitCampusServiceImpl}）：
     * <ol>
     *   <li>为入参 {@code campus} 自动填充当前系统时间至 {@code updateTime}；</li>
     *   <li>调用 {@code DoupiRecruitCampusMapper#updateDoupiRecruitCampus(DoupiRecruitCampus)} 按主键 {@code campusId} 动态更新非空字段。</li>
     * </ol>
     * 事务与校验说明：无 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasPermi('recruit:campus:edit')")} 校验；无参数校验注解。<br>
     * 异常与边界处理：若 {@code campus} 为 {@code null} 将触发 {@link NullPointerException}；若 {@code campusId} 不存在则返回 {@code 0}（控制器据此转为失败提示）。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /recruit/campus}（{@code DoupiRecruitCampusController#edit}）；</li>
     *   <li>内部依赖：实现类调用 {@code DateUtils#getNowDate()}、{@code DoupiRecruitCampusMapper#updateDoupiRecruitCampus(DoupiRecruitCampus)}；</li>
     *   <li>下游交互：更新数据表 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回受影响行数至控制器 {@code toAjax(int)} 封装为 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param campus 待更新的校区实体（非空，必须包含 {@code campusId}）
     * @return 受影响行数（更新成功返回 {@code 1}，记录不存在返回 {@code 0}）
     */
    public int updateDoupiRecruitCampus(DoupiRecruitCampus campus);

    /**
     * 根据校区主键 ID 删除校区信息
     * <p>
     * 业务逻辑步骤（依据实现类 {@code DoupiRecruitCampusServiceImpl}）：
     * 直接委托 {@code DoupiRecruitCampusMapper#deleteDoupiRecruitCampusById(String)} 物理删除指定主键的校区记录。
     * 事务与校验说明：无 {@code @Transactional}；接口层面无权限/参数校验注解。<br>
     * 异常与边界处理：若 {@code campusId} 不存在或为 {@code null} 则删除 {@code 0} 行并返回 {@code 0}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：接口契约方法（当前 {@code DoupiRecruitCampusController} 未开放删除端点，保留供内部或后续维护接口调用）；</li>
     *   <li>内部依赖：实现类调用 {@code DoupiRecruitCampusMapper#deleteDoupiRecruitCampusById(String)}；</li>
     *   <li>下游交互：删除数据表 {@code doupi_recruit_campus} 指定行；</li>
     *   <li>返回流向：返回数据库删除受影响行数。</li>
     * </ul>
     *
     * @param campusId 待删除的校区主键 ID
     * @return 受影响行数（删除成功返回 {@code 1}，未匹配记录返回 {@code 0}）
     */
    public int deleteDoupiRecruitCampusById(String campusId);
}