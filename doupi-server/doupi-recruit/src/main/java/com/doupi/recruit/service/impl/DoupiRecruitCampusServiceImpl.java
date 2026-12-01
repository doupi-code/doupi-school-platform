package com.doupi.recruit.service.impl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.common.utils.DateUtils;
import com.doupi.recruit.domain.DoupiRecruitCampus;
import com.doupi.recruit.mapper.DoupiRecruitCampusMapper;
import com.doupi.recruit.service.IDoupiRecruitCampusService;

/**
 * 校区信息 Service 业务层实现类（后端分层：ServiceImpl）
 * <p>
 * 所属模块：{@code doupi-recruit}（招生与访校预约管理模块）。<br>
 * 核心职责：实现 {@link IDoupiRecruitCampusService} 契约，负责学校各校区基础档案信息（校区名称、标题、简介、
 * 图文介绍、地址、经纬度、联系电话、学校性质、学段、封面图、发布状态、排序号等）的增删改查业务编排，并在写入时
 * 维护实体创建时间与更新时间。<br>
 * 依赖组件与工具：
 * <ul>
 *   <li>{@link DoupiRecruitCampusMapper}：MyBatis 校区数据访问接口（对应表 {@code doupi_recruit_campus}）；</li>
 *   <li>{@link DoupiRecruitCampus}：校区信息领域实体；</li>
 *   <li>{@link DateUtils}：系统日期时间工具类（用于填充实体 {@code createTime} / {@code updateTime}）；</li>
 *   <li>Spring Framework（{@code @Service}、{@code @Autowired}）。</li>
 * </ul>
 * 业务定位与适用场景：服务于管理后台「校区信息管理」模块，提供校区列表查询、详情读取及内容更新能力。
 * （注：面向小程序访客公开的校区只读展示走 {@code MiniPublicService} 白名单投影路径，不直接经过本实现类。）
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：{@code DoupiRecruitCampusController}（{@code GET /recruit/campus/list}、{@code GET /recruit/campus}、{@code GET /recruit/campus/{campusId}}、{@code PUT /recruit/campus}）；</li>
 *   <li>下游依赖：{@link DoupiRecruitCampusMapper}（{@code selectDoupiRecruitCampusById}、{@code selectDoupiRecruitCampusList}、{@code insertDoupiRecruitCampus}、{@code updateDoupiRecruitCampus}、{@code deleteDoupiRecruitCampusById}）
 *       → MySQL 数据表 {@code doupi_recruit_campus}。</li>
 * </ul>
 *
 * @author doupi
 */
@Service
public class DoupiRecruitCampusServiceImpl implements IDoupiRecruitCampusService 
{
    /**
     * 校区信息持久化 Mapper（直接映射表 {@code doupi_recruit_campus}）
     */
    @Autowired
    private DoupiRecruitCampusMapper campusMapper;

    /**
     * 根据校区主键 ID 查询单条校区详情
     * <p>
     * 核心业务逻辑步骤：
     * 直接委托 {@code campusMapper.selectDoupiRecruitCampusById(campusId)} 按主键 {@code campus_id} 查询并返回完整校区实体。<br>
     * 事务、权限与参数校验说明：未标注 {@code @Transactional}；服务层无权限与参数校验注解（上游控制器 {@code getInfo} 亦未加 {@code @PreAuthorize}，当路径未传 ID 时默认回退为 {@code "default"}）。<br>
     * 异常与边界处理：当 {@code campusId} 为 {@code null}、空串或数据库中不存在匹配主键时，返回 {@code null}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/campus} / {@code GET /recruit/campus/{campusId}}（{@code DoupiRecruitCampusController#getInfo}）；</li>
     *   <li>内部依赖：{@code DoupiRecruitCampusMapper#selectDoupiRecruitCampusById(String)}；</li>
     *   <li>下游交互：查询 MySQL 表 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回 {@link DoupiRecruitCampus} 或 {@code null} 至 {@code DoupiRecruitCampusController#getInfo}，封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param campusId 校区主键标识（字符串编码，如 {@code "default"}，对应 {@code doupi_recruit_campus.campus_id}）
     * @return 匹配的 {@link DoupiRecruitCampus} 实体对象；记录不存在时返回 {@code null}
     */
    @Override
    public DoupiRecruitCampus selectDoupiRecruitCampusById(String campusId)
    {
        return campusMapper.selectDoupiRecruitCampusById(campusId);
    }

    /**
     * 按条件查询校区信息列表
     * <p>
     * 核心业务逻辑步骤：
     * 委托 {@code campusMapper.selectDoupiRecruitCampusList(campus)} 按校区名称（模糊匹配）与发布状态（精确匹配）查询，并按 {@code sort_order ASC} 排序返回。<br>
     * 事务、权限与参数校验说明：未标注 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasAnyPermi('recruit:campus:list,recruit:campus:edit')")} 拦截；无参数校验注解。<br>
     * 异常与边界处理：传入空对象或字段全空时返回全量校区列表；无匹配数据时返回空集合 {@code []}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code GET /recruit/campus/list}（{@code DoupiRecruitCampusController#list}）；</li>
     *   <li>内部依赖：{@code DoupiRecruitCampusMapper#selectDoupiRecruitCampusList(DoupiRecruitCampus)}；</li>
     *   <li>下游交互：查询 MySQL 表 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回 {@code List<DoupiRecruitCampus>} 至 {@code DoupiRecruitCampusController#list}，封装为 {@code AjaxResult} 返回前端。</li>
     * </ul>
     *
     * @param campus 校区过滤条件实体（支持 {@code campusName} 与 {@code published} 过滤，可为空对象）
     * @return 按 {@code sort_order} 升序排列的 {@link DoupiRecruitCampus} 列表
     */
    @Override
    public List<DoupiRecruitCampus> selectDoupiRecruitCampusList(DoupiRecruitCampus campus)
    {
        return campusMapper.selectDoupiRecruitCampusList(campus);
    }

    /**
     * 新增校区信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@code DateUtils.getNowDate()} 为入参实体填充 {@code createTime}（保持内存实体状态完整，底层 XML 插入同时也会写入 {@code sysdate()}）；</li>
     *   <li>调用 {@code campusMapper.insertDoupiRecruitCampus(campus)} 插入新校区记录并返回受影响行数。</li>
     * </ol>
     * 事务、权限与参数校验说明：未标注 {@code @Transactional}；服务层无权限与参数校验注解。<br>
     * 异常与边界处理：若 {@code campus} 为 {@code null} 将在调用 {@code setCreateTime} 时抛出 {@link NullPointerException}；主键 {@code campusId} 冲突或必填列为空将抛出数据库异常。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：接口契约方法（当前 {@code DoupiRecruitCampusController} 尚未开放新增接口，预留给后续扩充校区新增功能）；</li>
     *   <li>内部依赖：{@code DateUtils#getNowDate()}、{@code DoupiRecruitCampusMapper#insertDoupiRecruitCampus(DoupiRecruitCampus)}；</li>
     *   <li>下游交互：插入 MySQL 表 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回数据库受影响行数（成功为 {@code 1}）。</li>
     * </ul>
     *
     * @param campus 待新增的校区信息实体（非空，需具备主键 {@code campusId} 与校区名称等字段）
     * @return 插入受影响行数（成功写入返回 {@code 1}）
     */
    @Override
    public int insertDoupiRecruitCampus(DoupiRecruitCampus campus)
    {
        // 预先填充内存实体的创建时间字段，保持对象状态与数据库写入一致
        campus.setCreateTime(DateUtils.getNowDate());
        return campusMapper.insertDoupiRecruitCampus(campus);
    }

    /**
     * 修改校区信息
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>调用 {@code DateUtils.getNowDate()} 刷新入参实体的 {@code updateTime}；</li>
     *   <li>调用 {@code campusMapper.updateDoupiRecruitCampus(campus)} 按主键 {@code campusId} 动态更新所有非空字段。</li>
     * </ol>
     * 事务、权限与参数校验说明：未标注 {@code @Transactional}；权限由控制器 {@code @PreAuthorize("@ss.hasPermi('recruit:campus:edit')")} 校验；无参数校验注解。<br>
     * 异常与边界处理：若 {@code campus} 为 {@code null} 将抛出 {@link NullPointerException}；若 {@code campusId} 为空或未匹配到记录，返回 {@code 0}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：{@code PUT /recruit/campus}（{@code DoupiRecruitCampusController#edit}）；</li>
     *   <li>内部依赖：{@code DateUtils#getNowDate()}、{@code DoupiRecruitCampusMapper#updateDoupiRecruitCampus(DoupiRecruitCampus)}；</li>
     *   <li>下游交互：更新 MySQL 表 {@code doupi_recruit_campus}；</li>
     *   <li>返回流向：返回受影响行数至控制器 {@code toAjax(int)} 封装为 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param campus 待更新的校区实体（非空，必须包含 {@code campusId}）
     * @return 受影响行数（成功更新返回 {@code 1}，无匹配记录返回 {@code 0}）
     */
    @Override
    public int updateDoupiRecruitCampus(DoupiRecruitCampus campus)
    {
        // 刷新对象更新时间，便于审计及调用方后续读取实体状态
        campus.setUpdateTime(DateUtils.getNowDate());
        return campusMapper.updateDoupiRecruitCampus(campus);
    }

    /**
     * 根据校区主键 ID 删除校区信息
     * <p>
     * 核心业务逻辑步骤：
     * 直接调用 {@code campusMapper.deleteDoupiRecruitCampusById(campusId)} 物理删除指定主键的校区记录。<br>
     * 事务、权限与参数校验说明：未标注 {@code @Transactional}；服务层无权限与参数校验注解。<br>
     * 异常与边界处理：若 {@code campusId} 为 {@code null} 或记录不存在，返回受影响行数 {@code 0}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：接口契约方法（当前 {@code DoupiRecruitCampusController} 未暴露删除端点，保留供后续维护调用）；</li>
     *   <li>内部依赖：{@code DoupiRecruitCampusMapper#deleteDoupiRecruitCampusById(String)}；</li>
     *   <li>下游交互：删除 MySQL 表 {@code doupi_recruit_campus} 指定行；</li>
     *   <li>返回流向：返回受影响行数（删除成功为 {@code 1}，未命中为 {@code 0}）。</li>
     * </ul>
     *
     * @param campusId 待删除校区的字符串主键 ID
     * @return 受影响行数（成功返回 {@code 1}，未找到记录返回 {@code 0}）
     */
    @Override
    public int deleteDoupiRecruitCampusById(String campusId)
    {
        return campusMapper.deleteDoupiRecruitCampusById(campusId);
    }
}
