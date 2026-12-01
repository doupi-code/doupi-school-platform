package com.doupi.recruit.mapper;

import java.util.List;
import com.doupi.recruit.domain.DoupiRecruitCampus;

/**
 * 校区信息 Mapper 数据访问接口（绑定 XML：{@code DoupiRecruitCampusMapper.xml}）
 * <p>
 * 所属分层：Mapper（持久层 / MyBatis 数据访问映射接口）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）
 * <p>
 * 核心职责与功能定位：
 * <ul>
 *     <li>负责招生校区档案表 {@code doupi_recruit_campus} 的持久化映射操作，涵盖按字符串主键查询单校区、按校区名称与发布状态查询有序校区列表、新增校区、选择性更新校区资料及按主键删除校区。</li>
 *     <li>将数据库下划线字段（包括经纬度 {@code latitude}/{@code longitude}、办学性质 {@code nature}、学段 {@code section}、封面图 {@code cover_image}、发布状态 {@code published} 等）映射为 {@link DoupiRecruitCampus} 实体。</li>
 * </ul>
 * <p>
 * 核心依赖组件与第三方库：
 * <ul>
 *     <li>MyBatis 映射引擎：关联命名空间 {@code com.doupi.recruit.mapper.DoupiRecruitCampusMapper} 的 XML 映射语句及 {@code DoupiRecruitCampusResult}。</li>
 *     <li>{@link DoupiRecruitCampus}：校区信息实体对象，采用字符串型业务主键 {@code campusId}（如 {@code "default"}）。</li>
 *     <li>{@link List}：JDK 集合类型，承载按 {@code sort_order ASC} 排序的校区列表。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>服务于管理后台「校区信息管理」页面的校区列表展示、主/分校区详情回显及宣传资料编辑更新。</li>
 *     <li>注：小程序公共入口的校区列表与详情读取由 {@code MiniPublicService} 经 {@code MiniPublicMapper} 执行，本接口服务于管理后台与校区服务层。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>直接调用方：{@code DoupiRecruitCampusServiceImpl}（{@code IDoupiRecruitCampusService} 实现类）。</li>
 *             <li>间接上游入口：{@code DoupiRecruitCampusController}（{@code GET /recruit/campus/list}、{@code GET /recruit/campus}、{@code GET /recruit/campus/{campusId}}、{@code PUT /recruit/campus}）。</li>
 *         </ul>
 *     </li>
 *     <li>下游依赖与数据表：
 *         <ul>
 *             <li>XML 映射文件：{@code resources/mapper/recruit/DoupiRecruitCampusMapper.xml}。</li>
 *             <li>底层数据库表：{@code doupi_recruit_campus}。</li>
 *         </ul>
 *     </li>
 * </ul>
 *
 * @author doupi
 */
public interface DoupiRecruitCampusMapper 
{
    /**
     * 根据校区主键 ID 查询单个校区详细信息
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>通过预编译参数 {@code #{campusId}} 精确匹配 {@code doupi_recruit_campus.campus_id}；</li>
     *     <li>引用 {@code selectDoupiRecruitCampusVo} 查询校区全量展示及地理位置字段并封装为 {@link DoupiRecruitCampus}。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游 {@code DoupiRecruitCampusController#getInfo} 在未传入 {@code campusId} 时会自动回退为 {@code "default"} 后再触发本查询。<br>
     * 边界与异常处理：若 {@code campusId} 为 {@code null}、空串或库中不存在对应编码，SQL 返回空集，方法返回 {@code null}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusController#getInfo}（{@code GET /recruit/campus}、{@code GET /recruit/campus/{campusId}}）→ {@code DoupiRecruitCampusServiceImpl#selectDoupiRecruitCampusById(String)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitCampusMapper.xml#selectDoupiRecruitCampusById}（引用 {@code selectDoupiRecruitCampusVo} 与 {@code DoupiRecruitCampusResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_campus}。</li>
     *     <li>返回流向：返回 {@link DoupiRecruitCampus} 至服务层与控制器，封装为 {@code AjaxResult} 供前端详情回显。</li>
     * </ul>
     *
     * @param campusId 校区字符串主键 ID，对应表字段 {@code doupi_recruit_campus.campus_id}（默认主校区常用值为 {@code "default"}）
     * @return 匹配的 {@link DoupiRecruitCampus} 实体对象；无匹配记录时返回 {@code null}
     */
    public DoupiRecruitCampus selectDoupiRecruitCampusById(String campusId);

    /**
     * 按条件查询校区信息列表（按排序号升序）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>当 {@code campus.campusName} 非空时拼接模糊条件 {@code campus_name like concat('%', #{campusName}, '%')}；</li>
     *     <li>当 {@code campus.published} 非 {@code null} 时拼接发布状态过滤 {@code published = #{published}}；</li>
     *     <li>按 {@code sort_order ASC} 升序返回全部匹配校区记录。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游 {@code DoupiRecruitCampusController#list} 校验 {@code recruit:campus:list} 或 {@code recruit:campus:edit} 权限后直接传入空条件对象查询全量校区。<br>
     * 边界与异常处理：当 {@code campus} 为空对象时返回全部校区；若 {@code campus} 为 {@code null}，MyBatis 读取动态条件属性时将抛出参数解析异常；无数据时返回空 {@link List}。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusController#list}（{@code GET /recruit/campus/list}）→ {@code DoupiRecruitCampusServiceImpl#selectDoupiRecruitCampusList(DoupiRecruitCampus)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitCampusMapper.xml#selectDoupiRecruitCampusList}（引用 {@code selectDoupiRecruitCampusVo} 与 {@code DoupiRecruitCampusResult}）。</li>
     *     <li>下游交互：查询数据库表 {@code doupi_recruit_campus}。</li>
     *     <li>返回流向：返回 {@code List<DoupiRecruitCampus>} 至服务层及控制器，封装为 {@code AjaxResult} 供管理后台渲染校区列表。</li>
     * </ul>
     *
     * @param campus 校区过滤条件实体（不可为 {@code null}），支持 {@code campusName}（模糊）与 {@code published}（精确）筛选
     * @return 按 {@code sort_order} 升序排列的 {@link DoupiRecruitCampus} 列表；无匹配数据时返回空集合
     */
    public List<DoupiRecruitCampus> selectDoupiRecruitCampusList(DoupiRecruitCampus campus);

    /**
     * 新增校区信息记录
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>动态拼接 {@code campus} 中非空的校区字段（其中 {@code campusId} 与 {@code campusName} 需为非空字符串）；</li>
     *     <li>固定将 {@code create_time} 设置为数据库 {@code sysdate()}；</li>
     *     <li>向 {@code doupi_recruit_campus} 插入一条以业务字符串为主键的新校区记录。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：因本表采用字符串业务主键（XML 未配置 {@code useGeneratedKeys}），调用方必须预先生成并传入唯一非空的 {@code campusId}；若 {@code campusId} 重复将触发 {@code DuplicateKeyException}，若缺失必填列将触发数据完整性异常；目前 {@code DoupiRecruitCampusController} 暂未暴露新增端点，仅由 {@code DoupiRecruitCampusServiceImpl} 向下调用保留。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusServiceImpl#insertDoupiRecruitCampus(DoupiRecruitCampus)}（当前暂无 Controller HTTP 入口调用该 Service 方法）。</li>
     *     <li>内部依赖：{@code DoupiRecruitCampusMapper.xml#insertDoupiRecruitCampus}。</li>
     *     <li>下游交互：写入数据库表 {@code doupi_recruit_campus}。</li>
     *     <li>返回流向：返回插入受影响行数 {@code int} 至 {@code DoupiRecruitCampusServiceImpl}。</li>
     * </ul>
     *
     * @param campus 待新增的校区实体对象（不可为 {@code null}），必须携带唯一主键 {@code campusId} 与名称 {@code campusName}
     * @return 数据库受影响行数（{@code 1} 表示新增成功）
     */
    // 注意：doupi_recruit_campus 使用字符串业务主键 campus_id，而非自增主键，XML 中未启用 useGeneratedKeys
    public int insertDoupiRecruitCampus(DoupiRecruitCampus campus);

    /**
     * 按主键选择性更新校区信息
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>按非空规则动态构造 {@code SET} 字段（涵盖校区名称、标题、简介、详情、地址、经纬度、电话、性质、学段、封面图、发布状态与排序号）；</li>
     *     <li>自动将 {@code update_time} 更新为数据库当前时间 {@code sysdate()}；</li>
     *     <li>以 {@code where campus_id = #{campusId}} 定位待更新的校区记录。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}；
     * 上游 {@code DoupiRecruitCampusController#edit} 校验 {@code recruit:campus:edit} 权限并记录操作日志。<br>
     * 边界与异常处理：若 {@code campus.campusId} 为 {@code null}、空串或库中不存在该校区标识，SQL 执行不会报错（因 {@code update_time = sysdate()} 保证语法合法），但返回影响行数 {@code 0}，上层 {@code toAjax(0)} 将提示更新失败。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusController#edit}（{@code PUT /recruit/campus}）→ {@code DoupiRecruitCampusServiceImpl#updateDoupiRecruitCampus(DoupiRecruitCampus)}。</li>
     *     <li>内部依赖：{@code DoupiRecruitCampusMapper.xml#updateDoupiRecruitCampus}。</li>
     *     <li>下游交互：更新数据库表 {@code doupi_recruit_campus} 指定主键行。</li>
     *     <li>返回流向：返回受影响行数 {@code int} 至服务层与控制器，通过 {@code toAjax} 返回 {@code AjaxResult}。</li>
     * </ul>
     *
     * @param campus 待更新的校区实体对象（不可为 {@code null}），必须携带有效的 {@code campusId}
     * @return 数据库受影响行数（{@code 1} 表示更新成功，{@code 0} 表示未找到对应校区）
     */
    public int updateDoupiRecruitCampus(DoupiRecruitCampus campus);

    /**
     * 根据校区主键 ID 物理删除校区记录
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *     <li>执行 {@code delete from doupi_recruit_campus where campus_id = #{campusId}} 物理删除对应校区行。</li>
     * </ol>
     * 事务与校验说明：本接口方法未标注 {@code @Transactional}、{@code @PreAuthorize}/{@code @Anonymous} 或 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code campusId} 为 {@code null} 或库中无对应主键则返回 {@code 0}；目前 {@code DoupiRecruitCampusController} 未暴露删除端点，仅由 {@code DoupiRecruitCampusServiceImpl} 保留调用。
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code DoupiRecruitCampusServiceImpl#deleteDoupiRecruitCampusById(String)}（当前暂无 Controller HTTP 入口调用该 Service 方法）。</li>
     *     <li>内部依赖：{@code DoupiRecruitCampusMapper.xml#deleteDoupiRecruitCampusById}。</li>
     *     <li>下游交互：删除数据库表 {@code doupi_recruit_campus} 指定行。</li>
     *     <li>返回流向：返回删除受影响行数 {@code int} 至 {@code DoupiRecruitCampusServiceImpl}。</li>
     * </ul>
     *
     * @param campusId 待删除校区的主键 ID，对应表字段 {@code doupi_recruit_campus.campus_id}
     * @return 数据库受影响行数（{@code 1} 表示删除成功，{@code 0} 表示记录不存在）
     */
    public int deleteDoupiRecruitCampusById(String campusId);
}
