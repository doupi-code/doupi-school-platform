package com.doupi.web.controller.system;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.doupi.common.annotation.Log;
import com.doupi.common.core.controller.BaseController;
import com.doupi.common.core.domain.AjaxResult;
import com.doupi.common.core.domain.entity.SysDictType;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.system.service.ISysDictTypeService;

/**
 * 数据字典类型信息控制器
 *
 * <p>所属模块：doupi-admin（后台管理接口模块）<br>
 * 所属分层：Controller（控制层）<br>
 * 核心职责：负责数据字典类型（{@code sys_dict_type}）的分页列表查询、Excel 导出、详情查询、
 * 新增、修改（含关联字典数据 {@code dict_type} 级联同步）、批量删除校验、字典缓存全量刷新及下拉选项查询。</p>
 *
 * <p>依赖组件：
 * <ul>
 *   <li>{@link ISysDictTypeService}：字典类型业务与字典缓存管理服务（实现类 {@code SysDictTypeServiceImpl}）。</li>
 *   <li>{@link BaseController}：提供分页初始化、分页结果集包装、统一 {@link AjaxResult} 构建及当前用户名读取。</li>
 *   <li>{@link ExcelUtil}：字典类型数据 Excel 导出工具。</li>
 *   <li>Spring Security {@link PreAuthorize}、自定义 {@link Log} 切面与 {@link Validated} 请求体参数校验。</li>
 * </ul>
 * 业务定位与适用场景：支撑校园办公平台管理后台「系统管理 - 字典管理」主表维护，并为字典数据页及代码生成等模块提供字典类型选择框数据源。</p>
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端（通过 HTTP 请求访问 {@code /system/dict/type/**} 路径）；经代码索引核实，服务端暂无其他 Java 类直接引用本控制器。</li>
 *   <li>下游依赖：{@link ISysDictTypeService}（{@code SysDictTypeServiceImpl}） → {@code SysDictTypeMapper} 与 {@code SysDictDataMapper} → 操作数据库表 {@code sys_dict_type}、{@code sys_dict_data} 及字典缓存工具 {@code DictUtils}（Redis）。</li>
 * </ul></p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/system/dict/type")
public class SysDictTypeController extends BaseController
{
    /** 数据字典类型业务服务接口 */
    @Autowired
    private ISysDictTypeService dictTypeService;

    /**
     * 分页查询字典类型列表
     *
     * <p>业务步骤：
     * <ol>
     *   <li>调用 {@link #startPage()} 开启 PageHelper 分页上下文。</li>
     *   <li>按字典名称、状态、类型编码及创建时间起止范围查询字典类型集合。</li>
     *   <li>调用 {@link #getDataTable(List)} 封装分页表格响应返回。</li>
     * </ol>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:list')")}。<br>
     * 参数校验：未启用 {@code @Validated}，允许各筛选条件为空。</p>
     *
     * @param dictType 字典类型查询条件对象（支持 {@code dictName} 模糊、{@code dictType} 模糊、{@code status} 精确及 {@code params.beginTime/endTime} 过滤）
     * @return {@link TableDataInfo} 分页响应对象（包含 {@code code}、{@code msg}、{@code rows}、{@code total}）
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台字典类型列表页发起 {@code GET /system/dict/type/list}。</li>
     *   <li>内部依赖：调用 {@link BaseController#startPage()}、{@link ISysDictTypeService#selectDictTypeList(SysDictType)}、{@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：{@code SysDictTypeServiceImpl.selectDictTypeList} → {@code SysDictTypeMapper.selectDictTypeList} → 查询 {@code sys_dict_type} 表。</li>
     *   <li>返回流向：分页数据返回前端字典管理主表格渲染。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysDictType dictType)
    {
        // 紧贴查询前开启 PageHelper 线程级分页，确保只拦截随后的 selectDictTypeList 查询
        startPage();
        List<SysDictType> list = dictTypeService.selectDictTypeList(dictType);
        return getDataTable(list);
    }

    /**
     * 导出字典类型列表为 Excel 文件
     *
     * <p>业务步骤：按查询条件全量拉取匹配的字典类型列表（不分页），利用 {@link ExcelUtil} 导出为工作表名为「字典类型」的 Excel 下载流。<br>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:export')")}；并通过 {@code @Log} 记录导出审计日志。<br>
     * 参数校验：未启用 {@code @Validated}，筛选条件可为空。</p>
     *
     * @param response HTTP 响应对象，用于写入 Excel 文件输出流
     * @param dictType 字典类型查询过滤条件
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台字典类型页面点击导出触发 {@code POST /system/dict/type/export}。</li>
     *   <li>内部依赖：调用 {@link ISysDictTypeService#selectDictTypeList(SysDictType)} 与 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}。</li>
     *   <li>下游交互：{@code SysDictTypeServiceImpl.selectDictTypeList} → {@code SysDictTypeMapper.selectDictTypeList} → 查询 {@code sys_dict_type} 表；写入 HTTP 响应流。</li>
     *   <li>返回流向：无返回值（{@code void}），Excel 二进制内容直接推送至前端下载。</li>
     * </ul></p>
     */
    @Log(title = "字典类型", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:dict:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysDictType dictType)
    {
        // 导出需获取全量符合条件的字典类型，不调用 startPage()
        List<SysDictType> list = dictTypeService.selectDictTypeList(dictType);
        ExcelUtil<SysDictType> util = new ExcelUtil<SysDictType>(SysDictType.class);
        util.exportExcel(response, list, "字典类型");
    }

    /**
     * 根据字典主键查询字典类型详细信息
     *
     * <p>业务步骤：按主键 {@code dictId} 查询字典类型实体详情并包装为 {@link AjaxResult} 返回。<br>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:query')")}。<br>
     * 参数校验：路径参数 {@code Long dictId} 绑定；记录不存在时 {@code data} 为 {@code null}。</p>
     *
     * @param dictId 字典类型主键 ID，必传
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为 {@link SysDictType} 实体
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台点击修改字典类型加载详情时请求 {@code GET /system/dict/type/{dictId}}。</li>
     *   <li>内部依赖：调用 {@link ISysDictTypeService#selectDictTypeById(Long)} 与 {@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code SysDictTypeServiceImpl.selectDictTypeById} → {@code SysDictTypeMapper.selectDictTypeById} → 查询 {@code sys_dict_type} 表。</li>
     *   <li>返回流向：字典类型详情返回前端弹窗进行表单回填。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:query')")
    @GetMapping(value = "/{dictId}")
    public AjaxResult getInfo(@PathVariable Long dictId)
    {
        return success(dictTypeService.selectDictTypeById(dictId));
    }

    /**
     * 新增字典类型
     *
     * <p>业务步骤：
     * <ol>
     *   <li>通过 {@code @Validated} 校验 {@code dictName} 非空且长度不超过 100、{@code dictType} 非空且符合 {@code ^[a-z][a-z0-9_]*$} 命名规范。</li>
     *   <li>调用 {@link ISysDictTypeService#checkDictTypeUnique(SysDictType)} 校验字典类型编码是否已存在，若重复则返回错误消息。</li>
     *   <li>设置 {@code createBy} 为当前登录用户名。</li>
     *   <li>调用业务层插入 {@code sys_dict_type} 表并在 Redis 中初始化对应空缓存项。</li>
     * </ol>
     * 事务说明：未声明 {@code @Transactional}。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:add')")}；并通过 {@code @Log} 记录新增操作日志。<br>
     * 参数校验：启用 {@code @Validated} 校验 {@link SysDictType} 格式与必填约束。</p>
     *
     * @param dict 待新增的字典类型请求体对象
     * @return {@link AjaxResult} 统一响应对象；类型编码重复或插入失败返回错误响应，成功返回成功响应
     * @throws org.springframework.web.bind.MethodArgumentNotValidException 当字段格式或非空校验失败时抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台新增字典类型提交 {@code POST /system/dict/type}。</li>
     *   <li>内部依赖：调用 {@link ISysDictTypeService#checkDictTypeUnique(SysDictType)}、{@link BaseController#getUsername()}、{@link ISysDictTypeService#insertDictType(SysDictType)}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code SysDictTypeMapper.checkDictTypeUnique} / {@code insertDictType} 操作 {@code sys_dict_type} 表，并通过 {@code DictUtils.setDictCache} 预置缓存。</li>
     *   <li>返回流向：操作结果返回前端弹窗提示新增状态。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:add')")
    @Log(title = "字典类型", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysDictType dict)
    {
        // dictType 作为全系统检索字典项的唯一业务键，入库前必须拦截重复定义
        if (!dictTypeService.checkDictTypeUnique(dict))
        {
            return error("新增字典'" + dict.getDictName() + "'失败，字典类型已存在");
        }
        // 创建人由服务端当前登录用户推导，防止客户端伪造
        dict.setCreateBy(getUsername());
        return toAjax(dictTypeService.insertDictType(dict));
    }

    /**
     * 修改字典类型
     *
     * <p>业务步骤：
     * <ol>
     *   <li>通过 {@code @Validated} 校验请求体参数格式及非空约束。</li>
     *   <li>校验新 {@code dictType} 在排除自身 {@code dictId} 后是否唯一，若与其他字典类型冲突则返回错误提示。</li>
     *   <li>填充 {@code updateBy} 为当前操作用户名。</li>
     *   <li>调用业务层更新（下游 {@code SysDictTypeServiceImpl.updateDictType} 开启了 {@code @Transactional}：同步修改 {@code sys_dict_data} 中关联子项的 {@code dict_type}，再更新 {@code sys_dict_type} 主表并刷新 Redis 缓存）。</li>
     * </ol>
     * 事务说明：Controller 层无注解，但下游 {@code SysDictTypeServiceImpl.updateDictType} 标注了 {@code @Transactional}，确保主表与明细表 {@code dict_type} 级联同步处于同一事务。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:edit')")}；并通过 {@code @Log} 记录修改操作日志。<br>
     * 参数校验：启用 {@code @Validated}；若 {@code dict.getDictId()} 不存在，业务层读取 {@code oldDict} 时可能发生空指针异常。</p>
     *
     * @param dict 修改后的字典类型对象，需包含 {@code dictId} 及合法的 {@code dictName}、{@code dictType}
     * @return {@link AjaxResult} 统一响应对象；类型编码重复或更新失败返回错误响应，成功返回成功响应
     * @throws org.springframework.web.bind.MethodArgumentNotValidException 当参数校验失败时抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台修改字典类型提交 {@code PUT /system/dict/type}。</li>
     *   <li>内部依赖：调用 {@link ISysDictTypeService#checkDictTypeUnique(SysDictType)}、{@link BaseController#getUsername()}、{@link ISysDictTypeService#updateDictType(SysDictType)}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code SysDictTypeMapper.checkDictTypeUnique} / {@code selectDictTypeById} / {@code updateDictType}（{@code sys_dict_type} 表）与 {@code SysDictDataMapper.updateDictDataType} / {@code selectDictDataByType}（{@code sys_dict_data} 表），并更新 {@code DictUtils} 缓存。</li>
     *   <li>返回流向：操作结果返回至前端通知保存状态。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:edit')")
    @Log(title = "字典类型", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysDictType dict)
    {
        // 修改时同样校验 dictType 唯一性（排除自身 dictId），避免引发字典项归属混乱
        if (!dictTypeService.checkDictTypeUnique(dict))
        {
            return error("修改字典'" + dict.getDictName() + "'失败，字典类型已存在");
        }
        dict.setUpdateBy(getUsername());
        return toAjax(dictTypeService.updateDictType(dict));
    }

    /**
     * 批量删除字典类型
     *
     * <p>业务步骤：
     * <ol>
     *   <li>接收路径中的主键数组并交给业务层逐一处理。</li>
     *   <li>业务层校验每个字典类型在 {@code sys_dict_data} 中是否仍关联子项（{@code countDictDataByType > 0}），若已分配则抛出 {@link com.doupi.common.exception.ServiceException} 拒绝删除；否则删除主表记录并移除 Redis 中对应字典缓存。</li>
     *   <li>全部处理完成后返回成功响应。</li>
     * </ol>
     * 事务说明：未声明 {@code @Transactional}；若数组中间某项触发「已分配」异常，此前已删除的条目不会回滚。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:remove')")}；并通过 {@code @Log} 记录删除操作日志。<br>
     * 参数校验：路径数组绑定 {@code Long[]}；若包含不存在的 {@code dictId}，业务层取 {@code dictType.getDictType()} 可能触发空指针。</p>
     *
     * @param dictIds 待删除的字典类型主键 ID 数组，多个 ID 以逗号分隔
     * @return {@link AjaxResult} 统一成功响应对象
     * @throws com.doupi.common.exception.ServiceException 当待删字典类型下仍存在字典明细数据时由业务层抛出「xxx已分配,不能删除」
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台字典类型列表勾选删除或单行删除发起 {@code DELETE /system/dict/type/{dictIds}}。</li>
     *   <li>内部依赖：调用 {@link ISysDictTypeService#deleteDictTypeByIds(Long[])} 与 {@link BaseController#success()}。</li>
     *   <li>下游交互：{@code SysDictTypeMapper.selectDictTypeById} / {@code deleteDictTypeById}（{@code sys_dict_type} 表）、{@code SysDictDataMapper.countDictDataByType}（{@code sys_dict_data} 表）及 {@code DictUtils.removeDictCache}（Redis）。</li>
     *   <li>返回流向：成功结果或业务异常提示返回前端列表视图。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:remove')")
    @Log(title = "字典类型", businessType = BusinessType.DELETE)
    @DeleteMapping("/{dictIds}")
    public AjaxResult remove(@PathVariable Long[] dictIds)
    {
        dictTypeService.deleteDictTypeByIds(dictIds);
        return success();
    }

    /**
     * 刷新字典缓存
     *
     * <p>业务步骤：调用 {@link ISysDictTypeService#resetDictCache()}，先清空 Redis 中全部字典缓存键，再全量查询 {@code sys_dict_data} 中状态为正常（{@code "0"}）的字典项，按 {@code dictType} 分组并按 {@code dictSort} 升序排序后重新写入 Redis。<br>
     * 事务说明：无事务注解。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:remove')")}（复用字典删除权限标识）；并通过 {@code @Log} 记录清理操作日志。<br>
     * 参数校验：无入参；清空与加载之间存在极短并发窗口，期间读请求会通过 {@code selectDictDataByType} 自动回源数据库。</p>
     *
     * @return {@link AjaxResult} 统一成功响应对象
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台字典类型管理页点击「刷新缓存」按钮发起 {@code DELETE /system/dict/type/refreshCache}。</li>
     *   <li>内部依赖：调用 {@link ISysDictTypeService#resetDictCache()} 与 {@link BaseController#success()}。</li>
     *   <li>下游交互：{@code SysDictTypeServiceImpl.resetDictCache} → {@code DictUtils.clearDictCache}（清理 Redis）→ {@code SysDictDataMapper.selectDictDataList}（查询 {@code sys_dict_data} 表）→ {@code DictUtils.setDictCache}（重建 Redis 缓存）。</li>
     *   <li>返回流向：统一成功响应返回前端提示缓存刷新完毕。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:remove')")
    @Log(title = "字典类型", businessType = BusinessType.CLEAN)
    @DeleteMapping("/refreshCache")
    public AjaxResult refreshCache()
    {
        dictTypeService.resetDictCache();
        return success();
    }

    /**
     * 获取字典类型选择框列表
     *
     * <p>业务步骤：查询全部字典类型记录（不分页、不带过滤条件），包装为 {@link AjaxResult} 返回供前端下拉框渲染。<br>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：未标注 {@code @PreAuthorize}，已通过登录认证的用户均可获取全量字典类型选择列表。<br>
     * 参数校验：无入参；无记录时返回空列表。</p>
     *
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为全部 {@link SysDictType} 集合
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台字典数据页切换字典类型下拉框或代码生成配置页请求 {@code GET /system/dict/type/optionselect}。</li>
     *   <li>内部依赖：调用 {@link ISysDictTypeService#selectDictTypeAll()} 与 {@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code SysDictTypeServiceImpl.selectDictTypeAll} → {@code SysDictTypeMapper.selectDictTypeAll} → 查询 {@code sys_dict_type} 表。</li>
     *   <li>返回流向：字典类型列表返回前端下拉选择器组件渲染。</li>
     * </ul></p>
     */
    @GetMapping("/optionselect")
    public AjaxResult optionselect()
    {
        List<SysDictType> dictTypes = dictTypeService.selectDictTypeAll();
        return success(dictTypes);
    }
}
