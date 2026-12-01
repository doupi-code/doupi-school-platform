package com.doupi.recruit.controller;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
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
import com.doupi.common.enums.BusinessType;
import com.doupi.recruit.domain.DoupiRecruitBanner;
import com.doupi.recruit.domain.DoupiRecruitConfig;
import com.doupi.recruit.service.IDoupiRecruitConfigService;

/**
 * 招生配置与轮播图管理控制器（后端分层：Controller）
 * <p>
 * 所属模块：doupi-recruit（招生与访校管理模块）。<br>
 * 核心职责：提供招生键值对配置（如招生日历、排班与开放规则等）的按需读取与保存（存在更新/不存在新增），
 * 以及招生首页轮播图（Banner）的查询、新增、修改与删除接口。<br>
 * 核心依赖组件：
 * <ul>
 *   <li>{@link BaseController}：若依基础控制器，提供 {@code success} 与 {@code toAjax} 统一响应封装；</li>
 *   <li>{@link IDoupiRecruitConfigService}：招生配置与轮播图统一服务接口（实现类为 {@code DoupiRecruitConfigServiceImpl}）；</li>
 *   <li>Spring Security {@code @PreAuthorize} 与 {@link Log} 操作日志切面注解。</li>
 * </ul>
 * 业务定位与适用场景：服务于管理后台「招生配置」页面对招生日历、时段配额规则和宣传轮播图的维护，
 * 同时向前端展示/配置读取场景开放按键值查询配置与查询轮播图列表的只读接口。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：管理后台前端 API 模块（{@code doupi-web-admin-react/src/api/recruit/config.ts} 中的 {@code getRecruitConfig}，
 *       对应页面 {@code pages/recruit/config/index.tsx}）及轮播图管理调用方；</li>
 *   <li>下游依赖：{@link IDoupiRecruitConfigService}（{@code DoupiRecruitConfigServiceImpl}）
 *       → {@code DoupiRecruitConfigMapper}、{@code DoupiRecruitBannerMapper}
 *       → 数据表 {@code doupi_recruit_config}、{@code doupi_recruit_banner}。</li>
 * </ul>
 *
 * @author doupi
 */
@RestController
@RequestMapping("/recruit/config")
public class DoupiRecruitConfigController extends BaseController
{
    /** 招生配置与轮播图业务服务实例（由 Spring 容器自动注入） */
    @Autowired
    private IDoupiRecruitConfigService configService;

    /**
     * 根据配置键获取指定招生配置值
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>从路径变量提取 {@code configKey}；</li>
     *   <li>调用 {@link IDoupiRecruitConfigService#selectConfigByKey(String)} 查询 {@code doupi_recruit_config} 中匹配配置键的记录；</li>
     *   <li>若存在记录则提取其 {@code configValue}，若不存在则返回空字符串 {@code ""}，并通过 {@link BaseController#success(Object)} 返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；未加 {@code @PreAuthorize} 权限注解（只读键值查询）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：当 {@code configKey} 未配置时不会返回 {@code null}，而是兜底返回空字符串 {@code ""} 以避免前端 JSON 解析或表单回显出现空指针。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code GET /recruit/config/{configKey}}（{@code config.ts#getRecruitConfig} → {@code pages/recruit/config/index.tsx}）；</li>
     *   <li>内部依赖：{@link IDoupiRecruitConfigService#selectConfigByKey(String)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code DoupiRecruitConfigServiceImpl.selectConfigByKey} → {@code DoupiRecruitConfigMapper.selectDoupiRecruitConfigByKey} → 查询 {@code doupi_recruit_config}；</li>
     *   <li>返回流向：返回 {@link AjaxResult}（{@code data} 为配置值字符串或 {@code ""}）至前端配置页面。</li>
     * </ul>
     *
     * @param configKey 招生配置键名（路径参数，对应表 {@code doupi_recruit_config.config_key}）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为配置值字符串；键不存在时返回 {@code ""}
     */
    @GetMapping(value = "/{configKey}")
    public AjaxResult getConfig(@PathVariable("configKey") String configKey)
    {
        DoupiRecruitConfig config = configService.selectConfigByKey(configKey);
        // 配置键尚未初始化时统一返回空串而非 null，保证前端配置项解析与表单绑定安全
        return success(config != null ? config.getConfigValue() : "");
    }

    /**
     * 保存指定招生配置（存在则更新，不存在则新增）
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>从请求体 {@code Map<String, String>} 中提取 {@code configKey}、{@code configValue} 与 {@code remark}；</li>
     *   <li>调用 {@link IDoupiRecruitConfigService#saveConfig(String, String, String)}：先按 {@code configKey} 查库，若不存在则执行插入，若已存在则更新 {@code configValue} 与 {@code remark}；</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 封装受影响行数为 {@link AjaxResult} 返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:config:edit')")}；触发 {@link Log}（{@code BusinessType.UPDATE}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若并发同时首次写入同一 {@code configKey}，可能触发唯一键冲突或重复插入（依赖数据库约束）；若 {@code configKey} 或 {@code configValue} 为空串，Mapper XML 动态 SQL 会跳过对应列导致 SQL 异常或无法更新，调用方需保证传值完整。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台配置保存接口 {@code POST /recruit/config/save}；</li>
     *   <li>内部依赖：{@link IDoupiRecruitConfigService#saveConfig(String, String, String)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitConfigServiceImpl.saveConfig} → {@code DoupiRecruitConfigMapper.selectDoupiRecruitConfigByKey / insertDoupiRecruitConfig / updateDoupiRecruitConfig} → 读写 {@code doupi_recruit_config}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 保存结果给前端提示保存状态。</li>
     * </ul>
     *
     * @param body 配置参数 Map（JSON 请求体），需包含 {@code configKey}（配置键）、{@code configValue}（配置值字符串/JSON 串）及可选 {@code remark}（说明备注）
     * @return {@link AjaxResult} 保存操作结果（影响行数 &gt; 0 返回成功）
     */
    @PreAuthorize("@ss.hasPermi('recruit:config:edit')")
    @Log(title = "招生配置", businessType = BusinessType.UPDATE)
    @PostMapping("/save")
    public AjaxResult saveConfig(@RequestBody Map<String, String> body)
    {
        String key = body.get("configKey");
        String val = body.get("configValue");
        String remark = body.get("remark");
        return toAjax(configService.saveConfig(key, val, remark));
    }

    /**
     * 查询招生轮播图列表
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>接收查询条件实体 {@link DoupiRecruitBanner}（支持按标题模糊、状态精确过滤）；</li>
     *   <li>调用 {@link IDoupiRecruitConfigService#selectBannerList(DoupiRecruitBanner)} 按 {@code sort_order ASC} 排序查询全部匹配轮播图；</li>
     *   <li>使用 {@link BaseController#success(Object)} 包装返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；未加 {@code @PreAuthorize} 权限注解（只读查询）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：当查询条件为空或无匹配记录时，返回空列表 {@code []}。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台或展示端 {@code GET /recruit/config/banner/list}；</li>
     *   <li>内部依赖：{@link IDoupiRecruitConfigService#selectBannerList(DoupiRecruitBanner)} → {@link BaseController#success(Object)}；</li>
     *   <li>下游交互：{@code DoupiRecruitConfigServiceImpl.selectBannerList} → {@code DoupiRecruitBannerMapper.selectDoupiRecruitBannerList} → 查询 {@code doupi_recruit_banner}；</li>
     *   <li>返回流向：返回包含 {@code List<DoupiRecruitBanner>} 的 {@link AjaxResult} 供轮播图列表展示。</li>
     * </ul>
     *
     * @param banner 轮播图过滤条件对象（Query 参数绑定），支持 {@code title}（标题模糊）、{@code status}（状态：{@code active}/{@code inactive}）
     * @return {@link AjaxResult} 统一响应对象，{@code data} 为按 {@code sort_order} 升序排列的轮播图列表
     */
    @GetMapping("/banner/list")
    public AjaxResult listBanner(DoupiRecruitBanner banner)
    {
        List<DoupiRecruitBanner> list = configService.selectBannerList(banner);
        return success(list);
    }

    /**
     * 新增招生轮播图
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>接收请求体中的 {@link DoupiRecruitBanner} 对象；</li>
     *   <li>调用 {@link IDoupiRecruitConfigService#insertBanner(DoupiRecruitBanner)} 自动填充创建时间并写入数据库（主键回填至 {@code bannerId}）；</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 封装结果返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:config:edit')")}；触发 {@link Log}（{@code BusinessType.INSERT}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若数据库必填列（如标题、图片地址）缺失将抛出数据访问异常；插入 0 行返回错误响应。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code POST /recruit/config/banner}；</li>
     *   <li>内部依赖：{@link IDoupiRecruitConfigService#insertBanner(DoupiRecruitBanner)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitConfigServiceImpl.insertBanner} → {@code DoupiRecruitBannerMapper.insertDoupiRecruitBanner} → 插入 {@code doupi_recruit_banner}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 操作结果给前端轮播图管理页面。</li>
     * </ul>
     *
     * @param banner 轮播图新增实体（JSON 请求体），包含 {@code title}、{@code imageUrl}、{@code linkUrl}、{@code status}（{@code active}/{@code inactive}）、{@code sortOrder}
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('recruit:config:edit')")
    @Log(title = "招生轮播图", businessType = BusinessType.INSERT)
    @PostMapping("/banner")
    public AjaxResult addBanner(@RequestBody DoupiRecruitBanner banner)
    {
        return toAjax(configService.insertBanner(banner));
    }

    /**
     * 修改招生轮播图
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>接收请求体中的 {@link DoupiRecruitBanner} 更新实体；</li>
     *   <li>调用 {@link IDoupiRecruitConfigService#updateBanner(DoupiRecruitBanner)} 更新 {@code updateTime} 并按 {@code bannerId} 更新非空字段；</li>
     *   <li>调用 {@link BaseController#toAjax(int)} 返回操作结果。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:config:edit')")}；触发 {@link Log}（{@code BusinessType.UPDATE}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code bannerId} 为空或对应记录不存在则影响 0 行，{@code toAjax(0)} 返回错误响应。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code PUT /recruit/config/banner}；</li>
     *   <li>内部依赖：{@link IDoupiRecruitConfigService#updateBanner(DoupiRecruitBanner)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitConfigServiceImpl.updateBanner} → {@code DoupiRecruitBannerMapper.updateDoupiRecruitBanner} → 更新 {@code doupi_recruit_banner}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 操作结果至前端页面。</li>
     * </ul>
     *
     * @param banner 轮播图更新实体（JSON 请求体），必须包含 {@code bannerId} 及待修改字段
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('recruit:config:edit')")
    @Log(title = "招生轮播图", businessType = BusinessType.UPDATE)
    @PutMapping("/banner")
    public AjaxResult editBanner(@RequestBody DoupiRecruitBanner banner)
    {
        return toAjax(configService.updateBanner(banner));
    }

    /**
     * 删除指定招生轮播图
     * <p>
     * 业务逻辑步骤：
     * <ol>
     *   <li>从路径变量获取 {@code bannerId}；</li>
     *   <li>调用 {@link IDoupiRecruitConfigService#deleteBannerById(Long)} 物理删除对应轮播图记录；</li>
     *   <li>通过 {@link BaseController#toAjax(int)} 封装删除结果返回。</li>
     * </ol>
     * 事务与校验说明：未标注 {@code @Transactional}；权限校验 {@code @PreAuthorize("@ss.hasPermi('recruit:config:edit')")}；触发 {@link Log}（{@code BusinessType.DELETE}）；未使用 {@code @Validated}/{@code @Valid}。<br>
     * 边界与异常处理：若 {@code bannerId} 不存在则影响 0 行，{@code toAjax(0)} 返回失败提示。
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：管理后台 {@code DELETE /recruit/config/banner/{bannerId}}；</li>
     *   <li>内部依赖：{@link IDoupiRecruitConfigService#deleteBannerById(Long)} → {@link BaseController#toAjax(int)}；</li>
     *   <li>下游交互：{@code DoupiRecruitConfigServiceImpl.deleteBannerById} → {@code DoupiRecruitBannerMapper.deleteDoupiRecruitBannerById} → 删除 {@code doupi_recruit_banner}；</li>
     *   <li>返回流向：返回 {@link AjaxResult} 操作结果至前端删除回调。</li>
     * </ul>
     *
     * @param bannerId 轮播图主键 ID（路径参数，对应表 {@code doupi_recruit_banner.banner_id}）
     * @return {@link AjaxResult} 操作结果
     */
    @PreAuthorize("@ss.hasPermi('recruit:config:edit')")
    @Log(title = "招生轮播图", businessType = BusinessType.DELETE)
    @DeleteMapping("/banner/{bannerId}")
    public AjaxResult removeBanner(@PathVariable Long bannerId)
    {
        return toAjax(configService.deleteBannerById(bannerId));
    }
}
