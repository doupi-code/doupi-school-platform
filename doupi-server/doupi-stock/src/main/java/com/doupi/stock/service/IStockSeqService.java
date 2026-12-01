package com.doupi.stock.service;

/**
 * 教务与仓储业务单号生成 Service 接口
 * <p>
 * 所属分层：Service（业务逻辑接口层 / 基础公共支撑服务）
 * <p>
 * 所属模块：{@code doupi-stock}（校园仓储与物资管理模块，同时供 {@code doupi-edu} 教务模块跨模块复用）
 * <p>
 * 核心职责与整体功能定位：
 * <ul>
 *     <li>统一负责仓储与教务单据（入库单、出库单、盘点单、日常物资领退单）的日切唯一流水单号生成。</li>
 *     <li>对外屏蔽基于 Redis 每日递增缓存与数据库历史最大单号兜底回溯的序号管理细节，保证同一业务前缀在单日内的单号按 {@code 001} 起连续递增。</li>
 * </ul>
 * <p>
 * 依赖的核心组件 / 工具 / 第三方库：
 * <ul>
 *     <li>本接口方法仅依赖 JDK {@link String}，无其他第三方编译期依赖。</li>
 *     <li>实现层核心依赖（参见 {@code StockSeqServiceImpl}）：{@code RedisCache}（Redis 缓存组件）、{@code StockInMapper}、{@code StockOutMapper}、{@code SimpleDateFormat}、{@code TimeUnit}。</li>
 * </ul>
 * <p>
 * 业务定位与适用场景：
 * <ul>
 *     <li>作为底层编号生成器，在各类业务单据新增落库前调用，杜绝前端传号或并发提交导致的单号缺失与格式不统一问题。</li>
 *     <li>支持入库（{@code RK}）、出库（{@code CK}）、盘点（{@code PD}）及教务物资领用/回收（{@code LY}/{@code HS}）等业务编码前缀。</li>
 * </ul>
 * <p>
 * 【调用总览】
 * <ul>
 *     <li>上游调用方：
 *         <ul>
 *             <li>{@code com.doupi.stock.service.impl.StockInServiceImpl#insertEduStockIn}：传入 {@code "RK"} 生成入库单号。</li>
 *             <li>{@code com.doupi.stock.service.impl.StockOutServiceImpl#insertEduStockOut}：传入 {@code "CK"} 生成出库单号。</li>
 *             <li>{@code com.doupi.stock.service.impl.StockCheckServiceImpl#insertEduStockCheck}：传入 {@code "PD"} 生成盘点单号。</li>
 *             <li>{@code com.doupi.edu.service.impl.EduMaterialRecordServiceImpl}（{@code grantMaterial}、{@code returnMaterial}）：分别传入 {@code "LY"}（领用）、{@code "CK"}（同步出库）与 {@code "HS"}（回收）。</li>
 *         </ul>
 *     </li>
 *     <li>下游实现与依赖：
 *         <ul>
 *             <li>默认实现类：{@code com.doupi.stock.service.impl.StockSeqServiceImpl}。</li>
 *             <li>缓存交互：{@code RedisCache}（键格式 {@code seq:edu:{prefix}:{yyyyMMdd}}，过期时间 2 天）。</li>
 *             <li>数据库兜底交互：{@code StockInMapper#selectMaxInNo}（表 {@code edu_stock_in}）、{@code StockOutMapper#selectMaxOutNo}（表 {@code edu_stock_out}）。</li>
 *         </ul>
 *     </li>
 * </ul>
 */
public interface IStockSeqService 
{
    /**
     * 生成业务单号：前缀 + yyyyMMdd + 3位流水号（每日递增从 001 开始）
     * <p>
     * 核心业务逻辑步骤（参见 {@code StockSeqServiceImpl#generateNo}）：
     * <ol>
     *     <li>基于当前日期格式化 {@code yyyyMMdd}，拼装 Redis 缓存键 {@code "seq:edu:" + prefix + ":" + dateStr}。</li>
     *     <li>优先从 {@code RedisCache} 读取当日已发放的最新序号 {@code seqInt}；若缓存命中，直接复用作为当前基数 {@code seq}。</li>
     *     <li>若缓存未命中（如当天首次生号或 Redis 重启失效），对 {@code "RK"} 前缀调用 {@code StockInMapper.selectMaxInNo}、对 {@code "CK"} 前缀调用 {@code StockOutMapper.selectMaxOutNo} 查询当天最大单号，并截取后 3 位解析为初始基数（其他前缀或无历史数据时基数保持 {@code 0}）。</li>
     *     <li>将基数自增 {@code 1}，回写 {@code RedisCache}（设置 2 天过期自动清理历史键），最后按 {@code prefix + yyyyMMdd + %03d} 格式化返回。</li>
     * </ol>
     * <p>
     * 事务 / 权限 / 参数校验说明：
     * <ul>
     *     <li>事务：实现方法未标注 {@code @Transactional}，仅在实例方法上使用 {@code synchronized} 关键字控制单 JVM 实例内的并发串行取号（通常在调用方业务服务的事务内执行）。</li>
     *     <li>权限：内部基础设施接口，无直接对外 HTTP 接口及 {@code @PreAuthorize} 注解，权限由上游业务接口控制。</li>
     *     <li>参数校验：未标注 {@code @Validated}/{@code @Valid}。</li>
     * </ul>
     * <p>
     * 边界与异常说明：
     * <ul>
     *     <li>并发与多实例边界：实现类通过 JVM 级 {@code synchronized} 防同机并发重号；当单日同一前缀超过 999 单时，{@code String.format("%03d", seq)} 会自然扩展为 4 位及以上数字，不会截断。</li>
     *     <li>异常与空值边界：解析历史最大单号尾部数字时使用 {@code try-catch (Exception ignored)} 吞掉格式异常并回退从 {@code 001} 计起；若 Redis 不可用则会抛出底层 Redis 连接异常，若传入 {@code null} 前缀则会拼接出字面量 {@code "null"}。</li>
     *     <li>注意：仅 {@code "RK"} 与 {@code "CK"} 具备数据库最大单号兜底查询，{@code "PD"}、{@code "LY"}、{@code "HS"} 在 Redis 缓存丢失时会从 {@code 001} 重新计数。</li>
     * </ul>
     * <p>
     * 【调用链路】
     * <ul>
     *     <li>上游调用方：{@code StockInServiceImpl#insertEduStockIn}、{@code StockOutServiceImpl#insertEduStockOut}、{@code StockCheckServiceImpl#insertEduStockCheck}、{@code EduMaterialRecordServiceImpl#grantMaterial / returnMaterial}。</li>
     *     <li>内部依赖：实现类使用 {@code SimpleDateFormat("yyyyMMdd")} 与 {@code String#format("%03d", seq)}。</li>
     *     <li>下游交互：{@code RedisCache#getCacheObject / setCacheObject}（Redis Key {@code seq:edu:{prefix}:{yyyyMMdd}}）；缓存未命中时按前缀调用 {@code StockInMapper#selectMaxInNo}（表 {@code edu_stock_in}）或 {@code StockOutMapper#selectMaxOutNo}（表 {@code edu_stock_out}）。</li>
     *     <li>返回流向：返回格式化单号字符串，分别赋值写入 {@code StockIn.inNo}、{@code StockOut.outNo}、{@code StockCheck.checkNo} 及 {@code EduMaterialRecord.recordNo} 并持久化落库。</li>
     * </ul>
     * 
     * @param prefix 单号业务前缀（必填，常见取值：{@code "RK"}=入库单、{@code "CK"}=出库单、{@code "PD"}=盘点单、{@code "LY"}=教务物资领用、{@code "HS"}=教务物资回收）
     * @return 格式化后的业务单号字符串（例如 {@code "CK20261201001"}）
     */
    public String generateNo(String prefix);
}
