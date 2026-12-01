package com.doupi.web.controller.system;

import java.util.ArrayList;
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
import com.doupi.common.core.domain.entity.SysDictData;
import com.doupi.common.core.page.TableDataInfo;
import com.doupi.common.enums.BusinessType;
import com.doupi.common.utils.StringUtils;
import com.doupi.common.utils.poi.ExcelUtil;
import com.doupi.system.service.ISysDictDataService;
import com.doupi.system.service.ISysDictTypeService;

/**
 * 数据字典项信息控制器
 *
 * <p>所属模块：doupi-admin（后台管理接口模块）<br>
 * 所属分层：Controller（控制层）<br>
 * 核心职责：负责数据字典明细项（{@code sys_dict_data}）的分页查询、Excel 导出、单条详情查询、
 * 按字典类型读取有效字典列表、新增、修改以及批量删除接口的请求调度、权限拦截与结果封装。</p>
 *
 * <p>依赖组件：
 * <ul>
 *   <li>{@link ISysDictDataService}：字典数据项增删改查及缓存同步服务（实现类 {@code SysDictDataServiceImpl}）。</li>
 *   <li>{@link ISysDictTypeService}：提供按字典类型优先读取 Redis 缓存并回源数据库的查询服务（实现类 {@code SysDictTypeServiceImpl}）。</li>
 *   <li>{@link BaseController}：提供分页初始化、分页响应封装、统一 {@link AjaxResult} 构建及操作人用户名获取。</li>
 *   <li>{@link ExcelUtil}、{@link StringUtils}、Spring Security {@link PreAuthorize}、{@link Log} 与 {@link Validated}。</li>
 * </ul>
 * 业务定位与适用场景：支撑校园办公平台管理后台「系统管理 - 字典管理」的子项维护，并通过 {@code /system/dict/data/type/{dictType}} 为全平台前端表单、下拉框与状态标签提供标准化枚举字典数据。</p>
 *
 * <p>【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端及各业务模块页面（通过 HTTP 请求访问 {@code /system/dict/data/**} 路径）；经代码索引核实，服务端暂无其他 Java 类直接引用本控制器。</li>
 *   <li>下游依赖：{@link ISysDictDataService}（{@code SysDictDataServiceImpl}）与 {@link ISysDictTypeService}（{@code SysDictTypeServiceImpl}） → {@code SysDictDataMapper}（{@code SysDictDataMapper.xml}） → 数据库表 {@code sys_dict_data} 及字典缓存工具 {@code DictUtils}（底层为 Redis）。</li>
 * </ul></p>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/system/dict/data")
public class SysDictDataController extends BaseController
{
    /** 数据字典项业务服务接口 */
    @Autowired
    private ISysDictDataService dictDataService;

    /** 数据字典类型业务服务接口（用于按类型读取带缓存的字典项集合） */
    @Autowired
    private ISysDictTypeService dictTypeService;

    /**
     * 分页查询字典数据列表
     *
     * <p>业务步骤：
     * <ol>
     *   <li>调用 {@link #startPage()} 绑定 PageHelper 分页参数。</li>
     *   <li>按字典类型、标签模糊及状态过滤并按 {@code dict_sort} 升序查询字典数据集合。</li>
     *   <li>通过 {@link #getDataTable(List)} 封装分页表格对象返回。</li>
     * </ol>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:list')")}。<br>
     * 参数校验：未启用 {@code @Validated}，允许各筛选条件为空。</p>
     *
     * @param dictData 字典数据查询条件对象（支持 {@code dictType} 精确、{@code dictLabel} 模糊及 {@code status} 过滤）
     * @return {@link TableDataInfo} 分页表格响应对象（含 {@code code}、{@code msg}、{@code rows}、{@code total}）
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台字典数据管理页面请求 {@code GET /system/dict/data/list}。</li>
     *   <li>内部依赖：调用 {@link BaseController#startPage()}、{@link ISysDictDataService#selectDictDataList(SysDictData)}、{@link BaseController#getDataTable(List)}。</li>
     *   <li>下游交互：{@code SysDictDataServiceImpl.selectDictDataList} → {@code SysDictDataMapper.selectDictDataList} → 查询 {@code sys_dict_data} 表。</li>
     *   <li>返回流向：分页数据返回前端字典明细列表渲染。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysDictData dictData)
    {
        // 启动线程级分页拦截，随后立即执行列表查询以保证分页参数消费正确
        startPage();
        List<SysDictData> list = dictDataService.selectDictDataList(dictData);
        return getDataTable(list);
    }

    /**
     * 导出字典数据列表为 Excel 文件
     *
     * <p>业务步骤：按传入条件全量查询匹配的字典项集合（不分页），通过 {@link ExcelUtil} 导出为工作表名称为「字典数据」的 Excel 文件下载流。<br>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:export')")}；并通过 {@code @Log} 记录导出操作日志。<br>
     * 参数校验：未启用 {@code @Validated}，筛选条件可为空。</p>
     *
     * @param response HTTP 响应对象，用于输出 Excel 二进制下载流
     * @param dictData 字典数据筛选条件对象
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台字典数据页面点击导出触发 {@code POST /system/dict/data/export}。</li>
     *   <li>内部依赖：调用 {@link ISysDictDataService#selectDictDataList(SysDictData)} 与 {@link ExcelUtil#exportExcel(HttpServletResponse, List, String)}。</li>
     *   <li>下游交互：{@code SysDictDataServiceImpl.selectDictDataList} → {@code SysDictDataMapper.selectDictDataList} → 查询 {@code sys_dict_data} 表；写出到 HTTP 响应流。</li>
     *   <li>返回流向：无返回值（{@code void}），文件流直达前端浏览器下载。</li>
     * </ul></p>
     */
    @Log(title = "字典数据", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('system:dict:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SysDictData dictData)
    {
        // 导出需获取全部匹配记录，不调用 startPage()
        List<SysDictData> list = dictDataService.selectDictDataList(dictData);
        ExcelUtil<SysDictData> util = new ExcelUtil<SysDictData>(SysDictData.class);
        util.exportExcel(response, list, "字典数据");
    }

    /**
     * 根据字典编码查询字典数据详细信息
     *
     * <p>业务步骤：按主键 {@code dictCode} 查询单条字典项实体，并通过 {@link #success(Object)} 包装返回。<br>
     * 事务说明：无事务注解（只读查询）。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:query')")}。<br>
     * 参数校验：路径参数 {@code Long dictCode} 绑定；记录不存在时返回 {@code data = null}。</p>
     *
     * @param dictCode 字典数据主键编码，必传
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为 {@link SysDictData} 详情对象（未找到时为 {@code null}）
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台编辑字典数据时请求 {@code GET /system/dict/data/{dictCode}}。</li>
     *   <li>内部依赖：调用 {@link ISysDictDataService#selectDictDataById(Long)} 与 {@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code SysDictDataServiceImpl.selectDictDataById} → {@code SysDictDataMapper.selectDictDataById} → 查询 {@code sys_dict_data} 表。</li>
     *   <li>返回流向：详情数据返回至前端编辑表单进行回显。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:query')")
    @GetMapping(value = "/{dictCode}")
    public AjaxResult getInfo(@PathVariable Long dictCode)
    {
        return success(dictDataService.selectDictDataById(dictCode));
    }

    /**
     * 根据字典类型查询有效字典数据列表
     *
     * <p>业务步骤：
     * <ol>
     *   <li>调用 {@link ISysDictTypeService#selectDictDataByType(String)} 查询对应类型且状态正常的字典项列表（优先命中 Redis 缓存，未命中时回源数据库并写回缓存）。</li>
     *   <li>当服务层返回 {@code null} 时（该字典类型下无启用数据），兜底转换为空 {@link ArrayList}，避免前端遍历报空。</li>
     *   <li>封装为 {@link AjaxResult} 返回。</li>
     * </ol>
     * 事务说明：无事务注解。<br>
     * 权限校验：未标注 {@code @PreAuthorize}，已认证登录用户均可按类型拉取下拉字典项。<br>
     * 参数校验：路径参数 {@code dictType} 非空匹配；无数据时返回空集合而非 {@code null}。</p>
     *
     * @param dictType 字典类型编码（如 {@code sys_normal_disable}、{@code sys_user_sex} 等）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为状态正常（{@code status = '0'}）且按 {@code dict_sort} 升序排列的 {@link SysDictData} 列表，无数据时为空列表
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：前端各业务表单、搜索栏及状态枚举组件通过 {@code GET /system/dict/data/type/{dictType}} 加载字典选项。</li>
     *   <li>内部依赖：调用 {@link ISysDictTypeService#selectDictDataByType(String)}、{@link StringUtils#isNull(Object)}、{@link BaseController#success(Object)}。</li>
     *   <li>下游交互：{@code SysDictTypeServiceImpl.selectDictDataByType} → 优先读取 {@code DictUtils.getDictCache}（Redis），未命中时调用 {@code SysDictDataMapper.selectDictDataByType} 查询 {@code sys_dict_data} 表并写入缓存。</li>
     *   <li>返回流向：字典项列表返回前端供下拉框、单选框与表格字典标签翻译使用。</li>
     * </ul></p>
     */
    @GetMapping(value = "/type/{dictType}")
    public AjaxResult dictType(@PathVariable String dictType)
    {
        List<SysDictData> data = dictTypeService.selectDictDataByType(dictType);
        // 服务层在查无有效数据时返回 null，此处兜底为空集合以保证前端可直接按数组遍历渲染
        if (StringUtils.isNull(data))
        {
            data = new ArrayList<SysDictData>();
        }
        return success(data);
    }

    /**
     * 新增保存字典数据项
     *
     * <p>业务步骤：
     * <ol>
     *   <li>通过 {@code @Validated} 校验 {@code dictLabel}、{@code dictValue}、{@code dictType} 必填及长度限制。</li>
     *   <li>从当前登录会话获取操作人用户名写入 {@code createBy}。</li>
     *   <li>调用业务层插入数据库记录，并在插入成功后重新查询该 {@code dictType} 的最新有效列表刷新 Redis 缓存。</li>
     * </ol>
     * 事务说明：未声明 {@code @Transactional}；数据库写入成功后同步刷新对应类型缓存。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:add')")}；并通过 {@code @Log} 记录新增审计日志。<br>
     * 参数校验：启用 {@code @Validated} 校验 {@link SysDictData}（标签、键值、类型非空且不超过 100 字符；样式属性不超过 100 字符）。</p>
     *
     * @param dict 待新增的字典数据对象，需满足 Bean Validation 约束
     * @return {@link AjaxResult} 统一响应对象，受影响行数大于 0 返回成功，否则返回失败
     * @throws org.springframework.web.bind.MethodArgumentNotValidException 当请求体校验失败时由框架抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台新增字典项弹窗提交 {@code POST /system/dict/data}。</li>
     *   <li>内部依赖：调用 {@link BaseController#getUsername()}、{@link ISysDictDataService#insertDictData(SysDictData)}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code SysDictDataServiceImpl.insertDictData} → {@code SysDictDataMapper.insertDictData} / {@code selectDictDataByType} 操作 {@code sys_dict_data} 表，并通过 {@code DictUtils.setDictCache} 更新 Redis 缓存。</li>
     *   <li>返回流向：操作结果返回至前端刷新字典明细列表。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:add')")
    @Log(title = "字典数据", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysDictData dict)
    {
        // 从服务端安全上下文获取创建人，防止客户端伪造审计字段
        dict.setCreateBy(getUsername());
        return toAjax(dictDataService.insertDictData(dict));
    }

    /**
     * 修改保存字典数据项
     *
     * <p>业务步骤：
     * <ol>
     *   <li>通过 {@code @Validated} 校验请求体参数。</li>
     *   <li>从登录态获取当前操作用户名写入 {@code updateBy}。</li>
     *   <li>调用业务层更新数据库记录，并在更新成功后重新加载该字典类型的有效项列表覆盖 Redis 缓存。</li>
     * </ol>
     * 事务说明：未声明 {@code @Transactional}。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:edit')")}；并通过 {@code @Log} 记录更新操作日志。<br>
     * 参数校验：启用 {@code @Validated} 校验 {@link SysDictData} 必填及长度约束；若 {@code dictCode} 不存在则影响行数为 0 返回失败。</p>
     *
     * @param dict 修改后的字典数据对象，需包含主键 {@code dictCode} 及必填字段
     * @return {@link AjaxResult} 统一响应对象，更新成功返回成功响应，影响行数为 0 返回错误响应
     * @throws org.springframework.web.bind.MethodArgumentNotValidException 当参数校验不通过时抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台修改字典项弹窗提交 {@code PUT /system/dict/data}。</li>
     *   <li>内部依赖：调用 {@link BaseController#getUsername()}、{@link ISysDictDataService#updateDictData(SysDictData)}、{@link BaseController#toAjax(int)}。</li>
     *   <li>下游交互：{@code SysDictDataServiceImpl.updateDictData} → {@code SysDictDataMapper.updateDictData} / {@code selectDictDataByType} 操作 {@code sys_dict_data} 表，并调用 {@code DictUtils.setDictCache} 刷新 Redis 缓存。</li>
     *   <li>返回流向：操作结果返回前端提示保存状态。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:edit')")
    @Log(title = "字典数据", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysDictData dict)
    {
        // 由服务端登录上下文注入修改人信息
        dict.setUpdateBy(getUsername());
        return toAjax(dictDataService.updateDictData(dict));
    }

    /**
     * 批量删除字典数据项
     *
     * <p>业务步骤：
     * <ol>
     *   <li>将路径中的 {@code dictCodes} 数组传入业务层。</li>
     *   <li>业务层遍历每个编码：先查出所属 {@code dictType}，执行物理删除，再重查该类型剩余有效字典项覆盖 Redis 缓存。</li>
     *   <li>返回成功响应。</li>
     * </ol>
     * 事务说明：未声明 {@code @Transactional}；逐条删除并同步刷新缓存。<br>
     * 权限校验：{@code @PreAuthorize("@ss.hasPermi('system:dict:remove')")}；并通过 {@code @Log} 记录删除操作日志。<br>
     * 参数校验：路径数组绑定 {@code Long[]}；若传入不存在的 {@code dictCode}，业务层 {@code selectDictDataById} 返回 {@code null} 后读取 {@code getDictType()} 可能触发 {@link NullPointerException}。</p>
     *
     * @param dictCodes 待删除的字典数据主键 {@code dictCode} 数组
     * @return {@link AjaxResult} 统一成功响应对象
     * @throws NullPointerException 当传入的 {@code dictCodes} 包含数据库中不存在的编码时，业务层取 {@code data.getDictType()} 可能抛出
     *
     * <p>【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台字典数据列表勾选删除或单行删除发起 {@code DELETE /system/dict/data/{dictCodes}}。</li>
     *   <li>内部依赖：调用 {@link ISysDictDataService#deleteDictDataByIds(Long[])} 与 {@link BaseController#success()}。</li>
     *   <li>下游交互：{@code SysDictDataServiceImpl.deleteDictDataByIds} → {@code SysDictDataMapper.selectDictDataById} / {@code deleteDictDataById} / {@code selectDictDataByType} 操作 {@code sys_dict_data} 表，并更新 Redis 缓存。</li>
     *   <li>返回流向：成功结果返回前端刷新字典数据表格。</li>
     * </ul></p>
     */
    @PreAuthorize("@ss.hasPermi('system:dict:remove')")
    @Log(title = "字典类型", businessType = BusinessType.DELETE)
    @DeleteMapping("/{dictCodes}")
    public AjaxResult remove(@PathVariable Long[] dictCodes)
    {
        dictDataService.deleteDictDataByIds(dictCodes);
        return success();
    }
}
