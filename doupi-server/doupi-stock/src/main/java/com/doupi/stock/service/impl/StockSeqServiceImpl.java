package com.doupi.stock.service.impl;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.common.core.redis.RedisCache;
import com.doupi.stock.mapper.StockInMapper;
import com.doupi.stock.mapper.StockOutMapper;
import com.doupi.stock.service.IStockSeqService;

/**
 * 教务单号生成服务实现类
 * <p>
 * 所属模块：doupi-stock（校园物资与教务库存模块）<br>
 * 所属分层：ServiceImpl（业务逻辑实现层）
 * </p>
 * <p>
 * 核心职责与业务定位：为全平台入库、出库、盘点及教务物资发放/回收等单据提供统一的流水单号生成能力，
 * 单号固定格式为 {@code 业务前缀 + yyyyMMdd + 3位以上自增流水号}（每日从 {@code 001} 开始递增）。
 * 通过 Redis 缓存每日最新流水序号以提升生成性能，并在缓存失效时针对入库（{@code RK}）、出库（{@code CK}）
 * 单据自动回查数据库当日最大单号作为兜底，保障单号连续不重号。
 * </p>
 * <p>
 * 核心依赖组件：{@link RedisCache}（Redis 序列号缓存读写）、{@link StockInMapper}（入库单最大单号兜底查询）、
 * {@link StockOutMapper}（出库单最大单号兜底查询）、{@link IStockSeqService}（服务接口）。
 * </p>
 *
 * 【调用总览】
 * <ul>
 *   <li>上游调用方：
 *     <ul>
 *       <li>{@code StockInServiceImpl#insertEduStockIn}（{@code POST /stock/in}、{@code POST /edu/in}）：传入 {@code "RK"} 生成入库单号</li>
 *       <li>{@code StockOutServiceImpl#insertEduStockOut}（{@code POST /stock/out}、{@code POST /edu/out} 等）：传入 {@code "CK"} 生成出库单号</li>
 *       <li>{@code StockCheckServiceImpl#insertEduStockCheck}（{@code POST /stock/check}、{@code POST /edu/check}）：传入 {@code "PD"} 生成盘点单号</li>
 *       <li>{@code EduMaterialRecordServiceImpl#grantMaterial}（{@code POST /edu/material/grant}）：分别传入 {@code "LY"} 与 {@code "CK"} 生成教务领用单号及同步出库单号</li>
 *       <li>{@code EduMaterialRecordServiceImpl#returnMaterial}（{@code POST /edu/material/recovery}）：传入 {@code "HS"} 生成教务回收单号</li>
 *     </ul>
 *   </li>
 *   <li>下游依赖：
 *     <ul>
 *       <li>{@code RedisCache#getCacheObject} / {@code RedisCache#setCacheObject}：读写 Redis 序列键 {@code seq:edu:{prefix}:{yyyyMMdd}}</li>
 *       <li>{@code StockInMapper#selectMaxInNo}：当 {@code prefix="RK"} 且缓存缺失时查询表 {@code edu_stock_in} 当日最大 {@code in_no}</li>
 *       <li>{@code StockOutMapper#selectMaxOutNo}：当 {@code prefix="CK"} 且缓存缺失时查询表 {@code edu_stock_out} 当日最大 {@code out_no}</li>
 *     </ul>
 *   </li>
 * </ul>
 */
@Service
public class StockSeqServiceImpl implements IStockSeqService 
{
    /** Redis 缓存工具，用于保存并读取各业务前缀当日当前已分配的最大序号 */
    @Autowired
    private RedisCache redisCache;

    /** 入库单持久层 Mapper，用于在 Redis 缓存失效时查询表 edu_stock_in 当日最大入库单号 */
    @Autowired
    private StockInMapper stockInMapper;

    /** 出库单持久层 Mapper，用于在 Redis 缓存失效时查询表 edu_stock_out 当日最大出库单号 */
    @Autowired
    private StockOutMapper stockOutMapper;

    /**
     * 生成指定业务前缀的当日顺序单号（格式：{@code prefix + yyyyMMdd + 3位流水号}）。
     * <p>
     * 核心业务逻辑步骤：
     * <ol>
     *   <li>按当前系统时间格式化生成 8 位日期串 {@code yyyyMMdd}，拼装 Redis 序列键 {@code seq:edu:{prefix}:{yyyyMMdd}}。</li>
     *   <li>优先从 Redis 读取当日已使用的最大序号；若命中则直接作为基数。</li>
     *   <li>若 Redis 未命中（如当日首次生成或缓存过期/重启丢失），针对 {@code "RK"} 与 {@code "CK"} 前缀分别查询
     *       {@code edu_stock_in} / {@code edu_stock_out} 表中当日最大单号，并截取日期前缀后的 3 位流水号解析为基数。</li>
     *   <li>将基数自增 1，以 2 天过期时间回写 Redis，最后按至少 3 位零填充格式化输出完整单号。</li>
     * </ol>
     * </p>
     * <p>
     * 事务控制：未标注 {@code @Transactional}；方法使用 {@code synchronized} 修饰，保证单 JVM 实例内并发调用串行执行。<br>
     * 权限校验：无注解（访问权限由上游 Controller 的 {@code @PreAuthorize} 控制）。<br>
     * 参数校验：无 {@code @Validated}/{@code @Valid} 注解。
     * </p>
     * <p>
     * 边界与异常处理：
     * <ul>
     *   <li>未显式抛出受检或业务异常；若 Redis 服务不可用，底层 {@code RedisCache} 可能抛出 Spring Data Redis 运行时异常。</li>
     *   <li>若传入 {@code prefix} 非 {@code "RK"}/{@code "CK"}（如 {@code "PD"}/{@code "LY"}/{@code "HS"}）且缓存为空，
     *       不回查数据库，直接从 {@code 0} 自增生成 {@code ...001}。</li>
     *   <li>当历史最大单号长度不足或末尾流水号解析失败时，{@code catch (Exception ignored)} 静默忽略异常并保留 {@code seq = 0L}，防止脏数据阻塞开单。</li>
     *   <li>当单日序号超过 999 时，{@code String.format("%03d", seq)} 会自然输出 4 位数字；方法级 {@code synchronized} 仅保障单机线程安全，不支持多节点分布式互斥。</li>
     * </ul>
     * </p>
     *
     * 【调用链路】
     * <ul>
     *   <li>上游调用方：
     *     <ul>
     *       <li>{@code POST /stock/in}（{@code /edu/in}） → {@code StockInServiceImpl#insertEduStockIn} → 本方法({@code "RK"})</li>
     *       <li>{@code POST /stock/out}（{@code /edu/out}） → {@code StockOutServiceImpl#insertEduStockOut} → 本方法({@code "CK"})</li>
     *       <li>{@code POST /stock/check}（{@code /edu/check}） → {@code StockCheckServiceImpl#insertEduStockCheck} → 本方法({@code "PD"})</li>
     *       <li>{@code POST /edu/material/grant} → {@code EduMaterialRecordServiceImpl#grantMaterial} → 本方法({@code "LY"} / {@code "CK"})</li>
     *       <li>{@code POST /edu/material/recovery} → {@code EduMaterialRecordServiceImpl#returnMaterial} → 本方法({@code "HS"})</li>
     *     </ul>
     *   </li>
     *   <li>内部依赖：{@link SimpleDateFormat}、{@link RedisCache#getCacheObject(String)}、{@link RedisCache#setCacheObject(String, Object, Integer, TimeUnit)}。</li>
     *   <li>下游交互：读写 Redis 键 {@code seq:edu:{prefix}:{yyyyMMdd}}；缓存未命中时按前缀调用
     *       {@link StockInMapper#selectMaxInNo(String)}（表 {@code edu_stock_in}）或 {@link StockOutMapper#selectMaxOutNo(String)}（表 {@code edu_stock_out}）。</li>
     *   <li>返回流向：生成的单号字符串返回给各业务 ServiceImpl，赋值给单据主表的单号字段（{@code inNo}/{@code outNo}/{@code checkNo}/{@code recordNo}）并落库。</li>
     * </ul>
     *
     * @param prefix 单号业务前缀（如 {@code "RK"} 入库、{@code "CK"} 出库、{@code "PD"} 盘点、{@code "LY"} 教务发放、{@code "HS"} 教务回收），不可为 {@code null}
     * @return 生成的完整格式化单号，例如 {@code "RK20261201001"}
     */
    @Override
    public synchronized String generateNo(String prefix) 
    {
        // 按自然日隔离单号序列，保证每日流水号重新从 001 起算
        String dateStr = new SimpleDateFormat("yyyyMMdd").format(new Date());
        // 统一使用 seq:edu:{前缀}:{日期} 命名空间，避免不同业务前缀或不同日期相互覆盖
        String redisKey = "seq:edu:" + prefix + ":" + dateStr;
        Integer seqInt = redisCache.getCacheObject(redisKey);
        long seq = 0L;
        if (seqInt != null) 
        {
            seq = seqInt.longValue();
        } 
        else 
        {
            // 如果缓存为空，则从数据库查询当天最大单号兜底
            String searchPrefix = prefix + dateStr;
            String maxNo = null;
            // 当前仅入库(RK)与出库(CK)接入了主表最大单号反查兜底，用于防缓存清理或失效后重号
            if ("RK".equals(prefix)) 
            {
                maxNo = stockInMapper.selectMaxInNo(searchPrefix);
            } 
            else if ("CK".equals(prefix)) 
            {
                maxNo = stockOutMapper.selectMaxOutNo(searchPrefix);
            }
            // 仅当数据库返回单号至少包含前缀+日期+3位流水号时才截取解析，防止下标越界
            if (maxNo != null && maxNo.length() >= searchPrefix.length() + 3) 
            {
                try 
                {
                    // 截取日期后的固定 3 位数字序号作为当日恢复基数
                    String numPart = maxNo.substring(searchPrefix.length(), searchPrefix.length() + 3);
                    seq = Long.parseLong(numPart);
                } 
                // 历史非规范单号导致数字解析异常时静默兜底为 0，避免阻塞正常开单
                catch (Exception ignored) {}
            }
        }
        seq++;
        // 设置 2 天有效期：既覆盖跨日零点过渡期，又能在次日之后自动回收过期序列键
        redisCache.setCacheObject(redisKey, (int) seq, 2, TimeUnit.DAYS);
        // 流水号不足 3 位时左侧补零（如 1 -> 001），超过 999 时保留完整位数
        return prefix + dateStr + String.format("%03d", seq);
    }
}
