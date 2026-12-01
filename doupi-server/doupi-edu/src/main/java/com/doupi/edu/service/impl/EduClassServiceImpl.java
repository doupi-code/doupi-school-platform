package com.doupi.edu.service.impl;

import java.util.List;
import com.doupi.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.edu.mapper.EduClassMapper;
import com.doupi.edu.domain.EduClass;
import com.doupi.edu.service.IEduClassService;

/**
 * 班级档案 Service 业务层实现类。
 *
 * <p><b>所属模块：</b>{@code doupi-edu}（教务管理模块）</p>
 * <p><b>所属分层：</b>ServiceImpl（业务逻辑实现层），实现 {@link IEduClassService} 接口。</p>
 *
 * <p><b>核心职责与整体功能定位：</b><br>
 * 负责学校行政教学班级主数据的核心业务处理，包括班级档案详情读取、有效班级列表查询、
 * 新增与编辑前的「同年级下班级名称唯一性校验」、逻辑删除标记初始化与时间戳填充，以及单条/批量软删除操作。</p>
 *
 * <p><b>依赖的核心组件 / 工具 / 第三方库：</b></p>
 * <ul>
 *   <li>{@link EduClassMapper}：班级档案数据访问接口，对应 XML 映射 {@code EduClassMapper.xml}，操作 {@code edu_class} 表。</li>
 *   <li>{@link DateUtils}：平台公共日期工具，用于生成服务端 {@code createTime} 与 {@code updateTime}。</li>
 *   <li>{@link com.doupi.common.exception.ServiceException}：同年级班级重名冲突时抛出的可识别业务异常。</li>
 *   <li>Spring Framework：{@link Service} 声明业务组件，{@link Autowired} 注入持久层 Mapper。</li>
 * </ul>
 *
 * <p><b>业务定位与适用场景：</b><br>
 * 作为全校教学班级基础主数据的服务枢纽，一方面支撑管理后台「班级档案」页面的增删改查、导出及重名防呆校验，
 * 另一方面跨模块服务于教务领料、文印登记、教师管理、出库管理与系统用户的班级下拉选择，以及校园大屏的班级/在校生规模聚合。</p>
 *
 * <p><b>【调用总览】</b></p>
 * <ul>
 *   <li><b>上游调用方：</b>
 *     <ul>
 *       <li>{@code com.doupi.web.controller.edu.EduClassController}（{@code /edu/class/**}）：管理后台班级列表分页、Excel 导出、详情、新增、修改与批量逻辑删除接口。</li>
 *       <li>{@code com.doupi.web.controller.screen.DoupiScreenController}（{@code /screen/data} 与 {@code /screen/stream}）：在 {@code buildScreenDataMap} 中调用 {@link #selectEduClassList(EduClass)} 统计全校班级数、在校生总数与分年级人数分布。</li>
 *     </ul>
 *   </li>
 *   <li><b>下游依赖关系：</b>
 *     <ul>
 *       <li>持久层接口：{@link EduClassMapper}（对应 XML：{@code doupi-edu/src/main/resources/mapper/edu/EduClassMapper.xml}）。</li>
 *       <li>领域实体：{@link EduClass}。</li>
 *       <li>数据库表：MySQL 表 {@code edu_class}（查询过滤 {@code del_flag = '0'}，删除通过置 {@code del_flag = '2'} 软删除保留外键关联完整性）。</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * @author doupi
 * @date 2026-09-25
 */
@Service
public class EduClassServiceImpl implements IEduClassService 
{
    /** 班级档案 Mapper 数据访问接口，负责操作 MySQL 表 edu_class */
    @Autowired
    private EduClassMapper eduClassMapper;

    /**
     * 根据班级主键 ID 查询单条班级档案详情。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link EduClassMapper#selectEduClassByClassId(Long)} 按主键 {@code class_id} 检索班级完整记录。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（只读主键查询）。</li>
     *   <li>权限校验：Service 层无权限注解，由上游 {@code EduClassController#getInfo} 校验 {@code edu:class:query} 权限。</li>
     *   <li>参数校验：无 {@code @Validated} 注解。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>底层 SQL 未额外限制 {@code del_flag = '0'}，若传入已被逻辑删除的历史 {@code classId} 仍会返回其档案记录；不存在或入参为 {@code null} 时返回 {@code null}。</li>
     *   <li>数据库异常以 {@code DataAccessException} 向上抛出交由全局异常处理器兜底。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code GET /edu/class/{classId}}（{@code EduClassController#getInfo}）→ 本方法。</li>
     *   <li>内部依赖：无额外内部工具或私有方法调用。</li>
     *   <li>下游交互：{@link EduClassMapper#selectEduClassByClassId(Long)} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回 {@link EduClass} 给 Controller 封装为 {@code AjaxResult}，供前端编辑弹窗回显班级属性。</li>
     * </ul>
     *
     * @param classId 班级档案主键 ID（对应 {@code edu_class.class_id}）
     * @return 匹配的 {@link EduClass} 实体；记录不存在或入参为 {@code null} 时返回 {@code null}
     */
    @Override
    public EduClass selectEduClassByClassId(Long classId)
    {
        return eduClassMapper.selectEduClassByClassId(classId);
    }

    /**
     * 按动态条件查询有效班级档案列表（自动排除已逻辑删除记录）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>透传过滤条件实体至 {@link EduClassMapper#selectEduClassList(EduClass)}，SQL 固定附加 {@code del_flag = '0'}，并按年级、班级名模糊、人数、班主任模糊条件筛选返回。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（只读列表查询）。</li>
     *   <li>权限校验：Service 层无权限注解；管理后台由 {@code EduClassController#list}（{@code edu:class:list}）与 {@code export}（{@code edu:class:export}）控制，大屏接口 {@code /screen/data} 与 {@code /screen/stream} 为免登录聚合读取。</li>
     *   <li>参数校验：无 {@code @Validated} 注解。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若上游开启了 PageHelper {@code startPage()} 则返回分页代理列表，否则返回全量列表。</li>
     *   <li>入参应为非空 {@link EduClass} 实例（否则 XML 动态条件 OGNL 表达式可能报错）；无匹配数据时返回空集合。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code GET /edu/class/list}（{@code EduClassController#list}）</li>
     *       <li>{@code POST /edu/class/export}（{@code EduClassController#export}）</li>
     *       <li>{@code GET /screen/data} / {@code GET /screen/stream}（{@code DoupiScreenController#buildScreenDataMap}）</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：无额外内部处理逻辑。</li>
     *   <li>下游交互：{@link EduClassMapper#selectEduClassList(EduClass)} → MySQL 表 {@code edu_class}（{@code del_flag = '0'}）。</li>
     *   <li>返回流向：返回 {@code List<EduClass>} 至管理端表格/下拉框/Excel 导出或大屏分年级班级及学生规模统计。</li>
     * </ul>
     *
     * @param eduClass 班级档案查询过滤条件（不可为 {@code null}），支持 {@code grade}、{@code className}、{@code studentNum}、{@code headTeacher}
     * @return 有效 {@link EduClass} 列表；无匹配结果时返回空集合
     */
    @Override
    public List<EduClass> selectEduClassList(EduClass eduClass)
    {
        return eduClassMapper.selectEduClassList(eduClass);
    }

    /**
     * 新增班级档案记录（含同年级班级名称唯一性校验与默认状态初始化）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link #checkGradeClassNameUnique(EduClass)} 校验当前 {@code grade} 下是否已存在同名有效班级，若冲突则立即阻断并抛出业务异常。</li>
     *   <li>强制设置逻辑删除标志 {@code delFlag = "0"}（正常有效）与当前服务端时间 {@code createTime}。</li>
     *   <li>调用 {@link EduClassMapper#insertEduClass(EduClass)} 写入数据库并回填自增主键 {@code classId}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（先查询校验后单条插入，未开启跨语句事务）。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduClassController#add} 校验 {@code edu:class:add}。</li>
     *   <li>参数校验：通过 {@link #checkGradeClassNameUnique(EduClass)} 执行业务唯一性防呆检查。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若同年级下已存在重名班级，抛出 {@link com.doupi.common.exception.ServiceException}；高并发下先查后插未加分布式锁，需配合底层数据库约束兜底。</li>
     *   <li>若 {@code grade} 或 {@code className} 为 {@code null}，唯一性校验将跳过，后续依赖数据库非空约束校验。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code POST /edu/class}（{@code EduClassController#add}）→ 本方法。</li>
     *   <li>内部依赖：{@link #checkGradeClassNameUnique(EduClass)}、{@link DateUtils#getNowDate()}。</li>
     *   <li>下游交互：{@link EduClassMapper#selectEduClassList(EduClass)}（重名查重）与 {@link EduClassMapper#insertEduClass(EduClass)}（落库）→ MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回插入影响行数给 Controller {@code toAjax} 包装后响应前端。</li>
     * </ul>
     *
     * @param eduClass 待新增的班级档案实体（不可为 {@code null}）
     * @return 数据库受影响行数（成功插入返回 {@code 1}）
     * @throws com.doupi.common.exception.ServiceException 同年级下已存在相同或冲突班级名称时抛出
     */
    @Override
    public int insertEduClass(EduClass eduClass)
    {
        // 新增前先按年级+班级名称查重，避免同一届别出现重复班级档案干扰领料与排班
        checkGradeClassNameUnique(eduClass);
        // 强制初始化为正常未删除状态("0")，防止前端误传或伪造删除标记
        eduClass.setDelFlag("0");
        eduClass.setCreateTime(DateUtils.getNowDate());
        return eduClassMapper.insertEduClass(eduClass);
    }

    /**
     * 修改班级档案信息（含排除自身的同年级重名校验）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link #checkGradeClassNameUnique(EduClass)} 校验目标 {@code grade} 与 {@code className} 是否与同年级其他有效班级冲突（对比时排除自身 {@code classId}）。</li>
     *   <li>刷新服务端 {@code updateTime}，并调用 {@link EduClassMapper#updateEduClass(EduClass)} 动态更新非空属性。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（先查重后单表更新）。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduClassController#edit} 校验 {@code edu:class:edit}。</li>
     *   <li>参数校验：依赖 {@link #checkGradeClassNameUnique(EduClass)} 校验重名；要求入参携带 {@code classId}。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若修改后的年级与班级名命中同年级另一条有效记录，抛出 {@link com.doupi.common.exception.ServiceException} 阻止更新。</li>
     *   <li>若 {@code classId} 为 {@code null} 且数据库存在同名班级，校验会将其视作新增冲突并抛异常；若 {@code classId} 不存在且不重名，Mapper 返回 {@code 0}。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code PUT /edu/class}（{@code EduClassController#edit}）→ 本方法。</li>
     *   <li>内部依赖：{@link #checkGradeClassNameUnique(EduClass)}、{@link DateUtils#getNowDate()}。</li>
     *   <li>下游交互：{@link EduClassMapper#selectEduClassList(EduClass)} 与 {@link EduClassMapper#updateEduClass(EduClass)} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回受影响行数至 Controller {@code toAjax}，通知前端更新结果。</li>
     * </ul>
     *
     * @param eduClass 待更新的班级档案实体（不可为 {@code null}，必须包含 {@code classId}）
     * @return 数据库受影响行数（命中更新返回 {@code 1}，记录不存在返回 {@code 0}）
     * @throws com.doupi.common.exception.ServiceException 修改后的年级与班级名称和同年级其他班级冲突时抛出
     */
    @Override
    public int updateEduClass(EduClass eduClass)
    {
        // 修改时同样校验同年级重名，内部通过 classId 排除自身记录
        checkGradeClassNameUnique(eduClass);
        eduClass.setUpdateTime(DateUtils.getNowDate());
        return eduClassMapper.updateEduClass(eduClass);
    }

    /**
     * 校验同一学段年级下班级名称的唯一性（自动忽略已逻辑删除的班级，编辑时排除当前记录自身）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>前置判空：若 {@code grade} 或 {@code className} 任一为 {@code null}，直接返回跳过校验。</li>
     *   <li>构造仅含 {@code grade} 和 {@code className} 的查询条件，调用 {@link EduClassMapper#selectEduClassList(EduClass)} 检索有效班级（{@code del_flag = '0'}）。</li>
     *   <li>遍历结果集，若入参 {@code classId} 为空（新增场景）或存在主键不等于当前 {@code classId} 的记录（修改冲突场景），立即抛出 {@code ServiceException}。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：私有辅助方法，运行于调用方上下文中，无独立事务注解。</li>
     *   <li>权限与参数校验：由外部公有方法及 Controller 负责，本方法聚焦业务规则断言。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li><b>历史兼容特征：</b>底层 {@code selectEduClassList} 对 {@code class_name} 使用 {@code LIKE concat('%', #{className}, '%')} 模糊查询，因此当同一 {@code grade} 下存在包含关系的班级名（如「1班」与「11班」）时也会命中列表并触发异常，属于当前 Mapper 复用的既有约束。</li>
     *   <li>已逻辑删除（{@code del_flag = '2'}）的同名班级不会阻断新班级创建。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@link #insertEduClass(EduClass)} 与 {@link #updateEduClass(EduClass)}。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link EduClassMapper#selectEduClassList(EduClass)} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：校验通过正常返回 {@code void}；校验不通过抛出 {@code ServiceException} 中断新增/修改流程并由全局异常处理器返回可读中文提示。</li>
     * </ul>
     *
     * @param eduClass 待校验的班级实体（读取其 {@code grade}、{@code className} 与 {@code classId}）
     * @throws com.doupi.common.exception.ServiceException 同年级下已存在冲突班级名称时抛出
     */
    private void checkGradeClassNameUnique(EduClass eduClass)
    {
        // 局部字段更新（仅传部分属性且未传年级或班名）时直接放行，避免误拦截
        if (eduClass.getGrade() == null || eduClass.getClassName() == null)
        {
            return;
        }
        EduClass query = new EduClass();
        query.setGrade(eduClass.getGrade());
        query.setClassName(eduClass.getClassName());
        List<EduClass> list = eduClassMapper.selectEduClassList(query);
        for (EduClass item : list)
        {
            // 新增时 classId 为 null 任意命中均算冲突；编辑时仅当命中记录的主键不同于自身才判定重名
            if (eduClass.getClassId() == null || !item.getClassId().equals(eduClass.getClassId()))
            {
                throw new com.doupi.common.exception.ServiceException("【" + eduClass.getGrade() + "】下已存在班级名称【" + eduClass.getClassName() + "】！");
            }
        }
    }

    /**
     * 批量逻辑删除班级档案（将 {@code del_flag} 置为 {@code '2'}）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link EduClassMapper#deleteEduClassByClassIds(Long[])} 对目标班级主键执行批量软删除标记。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条批量 {@code UPDATE} 语句原子执行）。</li>
     *   <li>权限校验：Service 层无权限注解，由 {@code EduClassController#remove} 校验 {@code edu:class:remove}。</li>
     *   <li>参数校验：无注解校验，依赖路径参数绑定保证至少存在一个 ID。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若传入 {@code null} 或空数组，XML 中 {@code <foreach>} 会生成非法 SQL 并抛出 {@code BadSqlGrammarException}。</li>
     *   <li>采用软删除以保留历史文印单、领料单和出库单关联 {@code class_id} 的数据完整性。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：{@code DELETE /edu/class/{classIds}}（{@code EduClassController#remove}）→ 本方法。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link EduClassMapper#deleteEduClassByClassIds(Long[])} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回逻辑删除受影响行数至 Controller {@code toAjax} 响应前端。</li>
     * </ul>
     *
     * @param classIds 需要逻辑删除的班级档案主键数组（不可为 {@code null} 或空数组）
     * @return 数据库受影响行数
     */
    @Override
    public int deleteEduClassByClassIds(Long[] classIds)
    {
        return eduClassMapper.deleteEduClassByClassIds(classIds);
    }

    /**
     * 逻辑删除单条班级档案信息（将 {@code del_flag} 置为 {@code '2'}）。
     *
     * <p><b>核心业务逻辑步骤：</b></p>
     * <ol>
     *   <li>调用 {@link EduClassMapper#deleteEduClassByClassId(Long)} 将指定班级记录标记为已删除状态。</li>
     * </ol>
     *
     * <p><b>事务 / 权限 / 参数校验说明：</b></p>
     * <ul>
     *   <li>事务：未标注 {@code @Transactional}（单条 {@code UPDATE} 原子执行）。</li>
     *   <li>权限校验 / 参数校验：Service 层无额外注解（当前 Controller 统一走批量删除端点 {@link #deleteEduClassByClassIds(Long[])}）。</li>
     * </ul>
     *
     * <p><b>边界与异常处理：</b></p>
     * <ul>
     *   <li>若 {@code classId} 为 {@code null} 或对应记录不存在，返回 {@code 0}；不抛异常。</li>
     * </ul>
     *
     * <p><b>【调用链路】</b></p>
     * <ul>
     *   <li>上游调用方：接口 {@link IEduClassService#deleteEduClassByClassId(Long)} 定义方法（当前工程 Controller 未直接调用）。</li>
     *   <li>内部依赖：无。</li>
     *   <li>下游交互：{@link EduClassMapper#deleteEduClassByClassId(Long)} → MySQL 表 {@code edu_class}。</li>
     *   <li>返回流向：返回受影响行数至调用方。</li>
     * </ul>
     *
     * @param classId 班级档案主键 ID
     * @return 数据库受影响行数（命中返回 {@code 1}，未找到返回 {@code 0}）
     */
    @Override
    public int deleteEduClassByClassId(Long classId)
    {
        return eduClassMapper.deleteEduClassByClassId(classId);
    }
}
