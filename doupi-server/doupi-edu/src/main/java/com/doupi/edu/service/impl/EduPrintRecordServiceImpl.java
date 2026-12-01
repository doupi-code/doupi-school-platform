package com.doupi.edu.service.impl;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.doupi.common.exception.ServiceException;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.edu.domain.EduClass;
import com.doupi.edu.domain.EduPrintRecord;
import com.doupi.edu.domain.EduTeacher;
import com.doupi.edu.mapper.EduClassMapper;
import com.doupi.edu.mapper.EduPrintRecordMapper;
import com.doupi.edu.mapper.EduTeacherMapper;
import com.doupi.edu.service.IEduPrintRecordService;
import com.doupi.stock.domain.StockGoods;
import com.doupi.stock.domain.StockOut;
import com.doupi.stock.domain.StockOutItem;
import com.doupi.stock.mapper.StockGoodsMapper;
import com.doupi.stock.service.IStockOutService;
import com.doupi.system.service.ISysConfigService;

/**
 * 印刷登记Service业务层处理
 * 
 * @author doupi
 * @date 2026-09-25
 */
@Service
public class EduPrintRecordServiceImpl implements IEduPrintRecordService 
{
    @Autowired
    private EduPrintRecordMapper eduPrintRecordMapper;

    @Autowired
    private IStockOutService stockOutService;

    @Autowired
    private StockGoodsMapper stockGoodsMapper;

    @Autowired
    private EduTeacherMapper eduTeacherMapper;

    @Autowired(required = false)
    private EduClassMapper eduClassMapper;

    @Autowired(required = false)
    private ISysConfigService configService;

    /**
     * 查询印刷登记
     * 
     * @param printId 印刷登记主键
     * @return 印刷登记
     */
    @Override
    public EduPrintRecord selectEduPrintRecordByPrintId(Long printId)
    {
        return eduPrintRecordMapper.selectEduPrintRecordByPrintId(printId);
    }

    /**
     * 根据出库单ID查询关联印刷登记
     * 
     * @param outId 出库单主键
     * @return 印刷登记
     */
    @Override
    public EduPrintRecord selectEduPrintRecordByOutId(Long outId)
    {
        return eduPrintRecordMapper.selectEduPrintRecordByOutId(outId);
    }

    /**
     * 查询印刷登记列表
     * 
     * @param eduPrintRecord 印刷登记
     * @return 印刷登记
     */
    @Override
    public List<EduPrintRecord> selectEduPrintRecordList(EduPrintRecord eduPrintRecord)
    {
        return eduPrintRecordMapper.selectEduPrintRecordList(eduPrintRecord);
    }

    /**
     * 新增印刷登记（自动生成耗材出库单并扣减对应纸张库存）
     * 
     * @param eduPrintRecord 印刷登记
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertEduPrintRecord(EduPrintRecord eduPrintRecord)
    {
        lockSourceRegistration(eduPrintRecord);
        return doInsertEduPrintRecord(eduPrintRecord, null);
    }

    private void lockSourceRegistration(EduPrintRecord record)
    {
        if (record != null && StringUtils.isNotEmpty(record.getSourceConversationId())
                && StringUtils.isNotEmpty(record.getSourceMessageId()))
        {
            // InnoDB holds this row lock until the surrounding transaction commits or rolls back.
            // Unlike a Java monitor inside @Transactional, it also protects other server instances.
            eduPrintRecordMapper.lockSourceRegistration(record.getSourceConversationId().trim());
        }
    }

    private int doInsertEduPrintRecord(EduPrintRecord eduPrintRecord, java.util.Set<Long> currentBatchPrintIds)
    {
        // 保存时校验重复来源（防止两个页面并发或先后保存同一条聊天消息候选，绕过“选择重印”确认并重复扣库存）
        assertSourceNotDuplicate(eduPrintRecord, currentBatchPrintIds);

        // 校验申请教师与申请学生至少填写一项（学生直接填写姓名，无需建档）
        if (eduPrintRecord.getTeacherId() != null && eduPrintRecord.getTeacherId() <= 0)
        {
            eduPrintRecord.setTeacherId(null);
        }
        String normalizedStudentName = normalizeStudentName(eduPrintRecord.getStudentName());
        boolean hasTeacher = hasValidTeacherId(eduPrintRecord.getTeacherId());
        boolean hasStudent = StringUtils.isNotEmpty(normalizedStudentName);
        if (!hasTeacher && !hasStudent)
        {
            throw new ServiceException("申请教师和申请学生请至少填写一项！");
        }
        eduPrintRecord.setStudentName(normalizedStudentName != null ? normalizedStudentName : "");

        if (StringUtils.isEmpty(eduPrintRecord.getColorCategory()))
        {
            eduPrintRecord.setColorCategory("黑白");
        }
        eduPrintRecord.setAttachment(normalizeAttachmentForStorage(eduPrintRecord.getAttachment()));

        if (eduPrintRecord.getPaperGoodsId() == null && StringUtils.isNotEmpty(eduPrintRecord.getPaperType()))
        {
            StockGoods query = new StockGoods();
            List<StockGoods> allGoods = stockGoodsMapper.selectEduGoodsList(query);
            if (allGoods != null && !allGoods.isEmpty())
            {
                String pType = eduPrintRecord.getPaperType().toUpperCase();
                StockGoods matched = null;
                for (StockGoods g : allGoods)
                {
                    String name = g.getGoodsName() != null ? g.getGoodsName().toUpperCase() : "";
                    String spec = g.getSpec() != null ? g.getSpec().toUpperCase() : "";
                    if (name.contains(pType) || spec.contains(pType))
                    {
                        matched = g;
                        break;
                    }
                }
                if (matched == null)
                {
                    for (StockGoods g : allGoods)
                    {
                        String cat = g.getCategory() != null ? g.getCategory() : "";
                        String name = g.getGoodsName() != null ? g.getGoodsName() : "";
                        if ("1".equals(cat) || "3".equals(cat) || "纸张耗材".equals(cat) || name.contains("纸"))
                        {
                            matched = g;
                            break;
                        }
                    }
                }
                if (matched == null)
                {
                    matched = allGoods.get(0);
                }
                eduPrintRecord.setPaperGoodsId(matched.getGoodsId());
            }
        }
        if (eduPrintRecord.getPaperGoodsId() == null)
        {
            throw new ServiceException("必须选择用纸物品！请在仓储物资中添加对应纸张耗材");
        }
        if (eduPrintRecord.getPrintCount() == null || eduPrintRecord.getPrintCount() <= 0)
        {
            throw new ServiceException("印刷份数必须大于0！");
        }

        // 校验并计算每份页数与消耗总用纸量（支持单页印刷与双页印刷）
        Long pageCount = eduPrintRecord.getPageCount();
        if (pageCount == null || pageCount <= 0)
        {
            pageCount = 1L;
            eduPrintRecord.setPageCount(1L);
        }
        String printSide = StringUtils.isNotEmpty(eduPrintRecord.getPrintSide()) ? eduPrintRecord.getPrintSide() : "1";
        eduPrintRecord.setPrintSide(printSide);

        // 新登记由后端强制设置：模板用纸 1 张、印刷预览用纸 1 张
        long templatePaperCount = 1L;
        long previewPaperCount = 1L;
        eduPrintRecord.setTemplatePaperCount(templatePaperCount);
        eduPrintRecord.setPreviewPaperCount(previewPaperCount);

        // 每份耗纸张数：单页印刷为每份 pageCount 张；双页印刷为 (pageCount + 1) / 2 张
        long sheetsPerCopy = "2".equals(printSide) ? ((pageCount + 1) / 2) : pageCount;
        long formalSheets = eduPrintRecord.getPrintCount() * sheetsPerCopy;
        long extraSheets = templatePaperCount + previewPaperCount;
        long totalSheets = formalSheets + extraSheets;
        eduPrintRecord.setTotalPages(totalSheets);

        String sideDesc = "2".equals(printSide) ? "双页印刷" : "单页印刷";

        // 校验纸张库存
        StockGoods paperGoods = stockGoodsMapper.selectEduGoodsByGoodsId(eduPrintRecord.getPaperGoodsId());
        if (paperGoods == null)
        {
            throw new ServiceException("选中的用纸物品不存在！");
        }
        long currentStock = paperGoods.getStockNum() == null ? 0L : paperGoods.getStockNum();
        long conversionRate = paperGoods.getConversionRate() != null && paperGoods.getConversionRate() > 0 ? paperGoods.getConversionRate() : 1L;
        long remainSheets = paperGoods.getRemainSheets() == null ? 0L : paperGoods.getRemainSheets();
        // 实际库存总张数 = 整箱数 × 转换率 + 散张余量
        long totalStockNum = currentStock * conversionRate + remainSheets;
        if (totalStockNum < totalSheets)
        {
            throw new ServiceException("用纸【" + paperGoods.getGoodsName() + "】库存不足，当前库存为 " + totalStockNum
                    + " 张，本次印刷总耗纸需求为 " + totalSheets + " 张（" + eduPrintRecord.getPrintCount() + "份 × 每份" + pageCount + "页[" + sideDesc + "，耗纸" + sheetsPerCopy + "张/份] = " + formalSheets + "张 + 模板" + templatePaperCount + "张 + 预览" + previewPaperCount + "张）！");
        }

        // 获取申请教师姓名并优先从教师档案补全年级与班级；若仅填写申请学生则以学生姓名作为领用人
        String teacherDisplayName = StringUtils.isNotEmpty(eduPrintRecord.getTeacherName()) ? eduPrintRecord.getTeacherName().trim() : "";
        if (eduPrintRecord.getTeacherId() != null && eduTeacherMapper != null)
        {
            EduTeacher teacher = eduTeacherMapper.selectEduTeacherByTeacherId(eduPrintRecord.getTeacherId());
            if (teacher != null)
            {
                teacherDisplayName = teacher.getTeacherName();
                if (StringUtils.isEmpty(eduPrintRecord.getGrade()) && StringUtils.isNotEmpty(teacher.getGrade()))
                {
                    eduPrintRecord.setGrade(teacher.getGrade());
                }
                if (eduPrintRecord.getClassId() == null
                        && StringUtils.isEmpty(eduPrintRecord.getClassName())
                        && StringUtils.isNotEmpty(teacher.getClassIds()))
                {
                    try
                    {
                        String firstClassId = teacher.getClassIds().split(",")[0].trim();
                        eduPrintRecord.setClassId(Long.parseLong(firstClassId));
                    }
                    catch (Exception ignored) {}
                }
            }
        }
        String receiver = resolveApplicantReceiver(teacherDisplayName, normalizedStudentName);
        if (eduPrintRecord.getClassId() != null && eduPrintRecord.getClassId() > 0 && eduClassMapper != null)
        {
            EduClass ec = eduClassMapper.selectEduClassByClassId(eduPrintRecord.getClassId());
            if (ec != null)
            {
                if (StringUtils.isEmpty(eduPrintRecord.getClassName()))
                {
                    eduPrintRecord.setClassName(ec.getClassName());
                }
                if (StringUtils.isEmpty(eduPrintRecord.getGrade()) && StringUtils.isNotEmpty(ec.getGrade()))
                {
                    eduPrintRecord.setGrade(ec.getGrade());
                }
            }
        }

        String op = StringUtils.isNotEmpty(eduPrintRecord.getOperator()) ? eduPrintRecord.getOperator() : (StringUtils.isNotEmpty(eduPrintRecord.getCreateBy()) ? eduPrintRecord.getCreateBy() : "文印管理员");
        if (eduPrintRecord.getPrintTime() == null)
        {
            eduPrintRecord.setPrintTime(DateUtils.getNowDate());
        }
        if (StringUtils.isEmpty(eduPrintRecord.getOperator()))
        {
            eduPrintRecord.setOperator(op);
        }

        // 1. 自动生成一条「耗材出库」（out_type = '3'）类型的出库单（出库数量 = 正式印刷耗纸 + 模板1张 + 预览1张）
        StockOut stockOut = new StockOut();
        stockOut.setOutType("3"); // 3-耗材出库
        stockOut.setReceiver(receiver);
        stockOut.setOperator(op);
        stockOut.setOutTime(eduPrintRecord.getPrintTime());
        stockOut.setRemark("关联印刷登记【" + eduPrintRecord.getPrintName() + "】用纸出库(" + eduPrintRecord.getPrintCount() + "份 × 每份" + pageCount + "页[" + sideDesc + "] = " + formalSheets + "张 + 模板" + templatePaperCount + "张 + 预览" + previewPaperCount + "张 = " + totalSheets + "张)");

        List<StockOutItem> items = new ArrayList<>();
        StockOutItem item = new StockOutItem();
        item.setGoodsId(eduPrintRecord.getPaperGoodsId());
        item.setQuantity(totalSheets);
        items.add(item);
        stockOut.setItemList(items);

        // 调用出库服务（内部有强制事务保证单据生成与库存扣减）
        stockOutService.insertEduStockOut(stockOut);

        // 2. 回写关联出库单ID到印刷登记
        eduPrintRecord.setOutId(stockOut.getOutId());
        if (StringUtils.isEmpty(eduPrintRecord.getStatus()))
        {
            eduPrintRecord.setStatus("0"); // 默认 0-待印刷
        }
        eduPrintRecord.setDelFlag("0");
        if (eduPrintRecord.getPrintTime() == null)
        {
            eduPrintRecord.setPrintTime(DateUtils.getNowDate());
        }
        eduPrintRecord.setCreateTime(DateUtils.getNowDate());

        int rows = eduPrintRecordMapper.insertEduPrintRecord(eduPrintRecord);
        if (currentBatchPrintIds != null && eduPrintRecord.getPrintId() != null)
        {
            currentBatchPrintIds.add(eduPrintRecord.getPrintId());
        }
        return rows;
    }

    /**
     * 校验同一来源会话与消息是否已有有效登记（未确认重印时禁止重复入库扣纸）
     */
    private void assertSourceNotDuplicate(EduPrintRecord candidate, java.util.Set<Long> currentBatchPrintIds)
    {
        if (candidate == null || Boolean.TRUE.equals(candidate.getReprintConfirmed()))
        {
            return;
        }
        String convId = candidate.getSourceConversationId();
        String msgId = candidate.getSourceMessageId();
        if (StringUtils.isEmpty(convId) || StringUtils.isEmpty(msgId))
        {
            return;
        }
        // A locking/current read must see commits made while waiting for the source lock,
        // even if the enclosing transaction already has a REPEATABLE READ snapshot.
        List<EduPrintRecord> existingList = eduPrintRecordMapper.selectSourceRecordsForUpdate(convId.trim());
        if (existingList == null || existingList.isEmpty())
        {
            return;
        }
        for (EduPrintRecord existing : existingList)
        {
            if (existing == null || "2".equals(existing.getStatus()) || "2".equals(existing.getDelFlag()))
            {
                continue;
            }
            String existingConvId = existing.getSourceConversationId() != null ? existing.getSourceConversationId().trim() : "";
            if (!convId.trim().equals(existingConvId))
            {
                continue;
            }
            boolean isSameBatchSibling = currentBatchPrintIds != null && existing.getPrintId() != null && currentBatchPrintIds.contains(existing.getPrintId());
            if (isSameBatchSibling)
            {
                // 同一拆分批次内的试卷与答案允许共享基础消息ID，但不能连完整消息标识（含 #answer）都完全相同
                if (msgId.trim().equals(existing.getSourceMessageId() != null ? existing.getSourceMessageId().trim() : ""))
                {
                    throw new ServiceException("同一批次内包含重复的微信来源消息登记（单据 #" + existing.getPrintId() + "）！");
                }
                continue;
            }
            if (sourceMessageTokensOverlap(msgId, existing.getSourceMessageId()))
            {
                throw new ServiceException("该微信聊天记录已登记（单据 #" + existing.getPrintId()
                        + "），请勿重复提交！如需再次印刷，请在候选中点击「选择重印」后再保存。");
            }
        }
    }

    private boolean sourceMessageTokensOverlap(String candidateMsgId, String recordedMsgId)
    {
        if (StringUtils.isEmpty(candidateMsgId) || StringUtils.isEmpty(recordedMsgId))
        {
            return false;
        }
        java.util.Set<String> cTokens = splitNormalizedSourceTokens(candidateMsgId);
        java.util.Set<String> rTokens = splitNormalizedSourceTokens(recordedMsgId);
        for (String ct : cTokens)
        {
            if (rTokens.contains(ct))
            {
                return true;
            }
        }
        return false;
    }

    private java.util.Set<String> splitNormalizedSourceTokens(String raw)
    {
        java.util.Set<String> tokens = new java.util.HashSet<>();
        for (String part : raw.split(","))
        {
            String p = part.trim().replaceFirst("#answer$", "");
            if (!p.isEmpty())
            {
                tokens.add(p);
            }
        }
        return tokens;
    }

    /**
     * 批量新增印刷登记（同一事务，用于试卷和答案拆分为两条登记时原子保存，避免只保存一半）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertEduPrintRecordBatch(List<EduPrintRecord> eduPrintRecords)
    {
        if (eduPrintRecords == null || eduPrintRecords.isEmpty())
        {
            throw new ServiceException("批量新增的印刷登记记录不能为空！");
        }
        // Lock every source before processing a batch, in a consistent order to avoid
        // opposite-order batches deadlocking on their source rows.
        java.util.SortedMap<String, EduPrintRecord> sources = new java.util.TreeMap<>();
        for (EduPrintRecord record : eduPrintRecords)
        {
            if (record == null) throw new ServiceException("批量新增的印刷登记记录不能为空！");
            if (StringUtils.isNotEmpty(record.getSourceConversationId()) && StringUtils.isNotEmpty(record.getSourceMessageId()))
                sources.put(record.getSourceConversationId().trim(), record);
        }
        sources.values().forEach(this::lockSourceRegistration);
        int totalInserted = 0;
        java.util.Set<Long> currentBatchPrintIds = new java.util.HashSet<>();
        for (EduPrintRecord record : eduPrintRecords)
        {
            if (record == null)
            {
                throw new ServiceException("印刷登记记录不能为空！");
            }
            totalInserted += doInsertEduPrintRecord(record, currentBatchPrintIds);
        }
        return totalInserted;
    }

    /**
     * 统计微信导出会话已登记的有效记录数
     */
    @Override
    public java.util.Map<String, Integer> selectRegisteredConversationCounts(List<String> conversationIds)
    {
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        if (conversationIds != null)
        {
            for (String cid : conversationIds)
            {
                if (StringUtils.isNotEmpty(cid))
                {
                    counts.put(cid, 0);
                }
            }
        }
        EduPrintRecord query = new EduPrintRecord();
        List<EduPrintRecord> records = eduPrintRecordMapper.selectEduPrintRecordList(query);
        if (records == null)
        {
            return counts;
        }
        java.util.Set<String> filterSet = (conversationIds != null && !conversationIds.isEmpty())
                ? new java.util.HashSet<>(conversationIds) : null;
        for (EduPrintRecord r : records)
        {
            if (r == null || "2".equals(r.getStatus()) || "2".equals(r.getDelFlag()))
            {
                continue;
            }
            String cid = r.getSourceConversationId();
            if (StringUtils.isEmpty(cid))
            {
                continue;
            }
            if (filterSet != null && !filterSet.contains(cid))
            {
                continue;
            }
            counts.put(cid, counts.getOrDefault(cid, 0) + 1);
        }
        return counts;
    }

    /**
     * 修改印刷登记（待印刷状态下若库存相关字段变化，自动同步作废旧出库单并创建新出库单）
     * 
     * @param eduPrintRecord 印刷登记
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateEduPrintRecord(EduPrintRecord eduPrintRecord)
    {
        EduPrintRecord old = eduPrintRecordMapper.selectEduPrintRecordByPrintId(eduPrintRecord.getPrintId());
        if (old == null)
        {
            throw new ServiceException("印刷登记记录不存在！");
        }

        // 保留该记录原保存的模板用纸与预览用纸张数（历史记录为 0，不暗中补扣；新记录为 1+1）
        long savedTemplatePaper = old.getTemplatePaperCount() != null ? old.getTemplatePaperCount() : 0L;
        long savedPreviewPaper = old.getPreviewPaperCount() != null ? old.getPreviewPaperCount() : 0L;
        long savedExtraSheets = savedTemplatePaper + savedPreviewPaper;
        eduPrintRecord.setTemplatePaperCount(savedTemplatePaper);
        eduPrintRecord.setPreviewPaperCount(savedPreviewPaper);

        if (StringUtils.isEmpty(eduPrintRecord.getColorCategory()) && old != null)
        {
            eduPrintRecord.setColorCategory(old.getColorCategory());
        }

        if (eduPrintRecord.getStudentName() != null)
        {
            eduPrintRecord.setStudentName(normalizeStudentName(eduPrintRecord.getStudentName()));
        }
        if (eduPrintRecord.getTeacherId() != null && eduPrintRecord.getTeacherId() <= 0)
        {
            eduPrintRecord.setTeacherId(null);
            eduPrintRecord.setClearTeacher(Boolean.TRUE);
        }

        // 只有待印刷状态下的编辑才允许修改库存相关字段；完成印刷(status='1')或已作废(status='2')不再次扣纸或碰库存
        boolean isCompletingOrCancelling = "1".equals(eduPrintRecord.getStatus()) || "2".equals(eduPrintRecord.getStatus());

        Long effectiveTeacherId = Boolean.TRUE.equals(eduPrintRecord.getClearTeacher())
                ? null
                : (eduPrintRecord.getTeacherId() != null ? eduPrintRecord.getTeacherId() : old.getTeacherId());
        String effectiveStudentName = eduPrintRecord.getStudentName() != null
                ? eduPrintRecord.getStudentName()
                : (old.getStudentName() != null ? old.getStudentName().trim() : "");
        boolean applicantModified = eduPrintRecord.getTeacherId() != null
                || Boolean.TRUE.equals(eduPrintRecord.getClearTeacher())
                || eduPrintRecord.getStudentName() != null;
        if (!isCompletingOrCancelling && applicantModified
                && !hasValidTeacherId(effectiveTeacherId) && StringUtils.isEmpty(effectiveStudentName))
        {
            throw new ServiceException("申请教师和申请学生请至少填写一项！");
        }

        boolean stockNeedsSync = "0".equals(old.getStatus()) && !isCompletingOrCancelling && old.getOutId() != null;

        if (stockNeedsSync)
        {
            // 合并新旧值（前端可能只传部分字段）
            Long newPaperGoodsId = eduPrintRecord.getPaperGoodsId() != null ? eduPrintRecord.getPaperGoodsId() : old.getPaperGoodsId();
            Long newPrintCount = eduPrintRecord.getPrintCount() != null ? eduPrintRecord.getPrintCount() : old.getPrintCount();
            Long newPageCount = eduPrintRecord.getPageCount() != null ? eduPrintRecord.getPageCount() : old.getPageCount();
            String newPrintSide = StringUtils.isNotEmpty(eduPrintRecord.getPrintSide()) ? eduPrintRecord.getPrintSide() : old.getPrintSide();

            // 校验与重新计算耗纸量（按该记录已保存的 templatePaperCount 与 previewPaperCount 重新计算）
            if (newPageCount == null || newPageCount <= 0)
            {
                newPageCount = 1L;
            }
            if (newPrintCount == null || newPrintCount <= 0)
            {
                throw new ServiceException("印刷份数必须大于0！");
            }
            if (StringUtils.isEmpty(newPrintSide))
            {
                newPrintSide = "1";
            }
            long sheetsPerCopy = "2".equals(newPrintSide) ? ((newPageCount + 1) / 2) : newPageCount;
            long formalSheets = newPrintCount * sheetsPerCopy;
            long newTotalSheets = formalSheets + savedExtraSheets;

            // 对比是否有库存相关字段变化
            long oldTotalSheets = old.getTotalPages() != null ? old.getTotalPages() : 0L;
            boolean paperChanged = !java.util.Objects.equals(newPaperGoodsId, old.getPaperGoodsId());
            boolean sheetsChanged = newTotalSheets != oldTotalSheets;

            if (paperChanged || sheetsChanged)
            {
                // 1. 作废旧出库单，库存自动回退
                stockOutService.cancelEduStockOut(old.getOutId());

                // 2. 校验新库存（旧出库已作废，当前库存已包含回退量）
                StockGoods paperGoods = stockGoodsMapper.selectEduGoodsByGoodsId(newPaperGoodsId);
                if (paperGoods == null)
                {
                    throw new ServiceException("选中的用纸物品不存在！");
                }
                long currentStock = paperGoods.getStockNum() == null ? 0L : paperGoods.getStockNum();
                long conversionRate = paperGoods.getConversionRate() != null && paperGoods.getConversionRate() > 0 ? paperGoods.getConversionRate() : 1L;
                long remainSheets = paperGoods.getRemainSheets() == null ? 0L : paperGoods.getRemainSheets();
                long totalStockNum = currentStock * conversionRate + remainSheets;
                String sideDesc = "2".equals(newPrintSide) ? "双页印刷" : "单页印刷";
                String extraDesc = savedExtraSheets > 0
                        ? (" + 模板" + savedTemplatePaper + "张 + 预览" + savedPreviewPaper + "张")
                        : " [旧规则，未计入额外用纸]";
                if (totalStockNum < newTotalSheets)
                {
                    throw new ServiceException("用纸【" + paperGoods.getGoodsName() + "】库存不足，当前库存为 " + totalStockNum
                            + " 张，本次印刷总耗纸需求为 " + newTotalSheets + " 张（" + newPrintCount + "份 × 每份" + newPageCount + "页[" + sideDesc + "，耗纸" + sheetsPerCopy + "张/份] = " + formalSheets + "张" + extraDesc + "）！");
                }

                // 3. 创建新出库单扣减库存
                String effectiveTeacherName = "";
                if (hasValidTeacherId(effectiveTeacherId))
                {
                    if (java.util.Objects.equals(effectiveTeacherId, old.getTeacherId()) && StringUtils.isNotEmpty(old.getTeacherName()))
                    {
                        effectiveTeacherName = old.getTeacherName();
                    }
                    else if (eduTeacherMapper != null)
                    {
                        EduTeacher t = eduTeacherMapper.selectEduTeacherByTeacherId(effectiveTeacherId);
                        if (t != null && StringUtils.isNotEmpty(t.getTeacherName()))
                        {
                            effectiveTeacherName = t.getTeacherName();
                        }
                    }
                    if (StringUtils.isEmpty(effectiveTeacherName) && StringUtils.isNotEmpty(eduPrintRecord.getTeacherName()))
                    {
                        effectiveTeacherName = eduPrintRecord.getTeacherName().trim();
                    }
                }
                String receiver = resolveApplicantReceiver(effectiveTeacherName, effectiveStudentName);
                String op = StringUtils.isNotEmpty(eduPrintRecord.getOperator()) ? eduPrintRecord.getOperator() : old.getOperator();

                StockOut stockOut = new StockOut();
                stockOut.setOutType("3");
                stockOut.setReceiver(receiver);
                stockOut.setOperator(op);
                stockOut.setOutTime(eduPrintRecord.getPrintTime() != null ? eduPrintRecord.getPrintTime() : old.getPrintTime());
                stockOut.setRemark("关联印刷登记【" + (StringUtils.isNotEmpty(eduPrintRecord.getPrintName()) ? eduPrintRecord.getPrintName() : old.getPrintName())
                        + "】用纸出库(修改后 " + newPrintCount + "份 × 每份" + newPageCount + "页[" + sideDesc + "] = " + formalSheets + "张" + extraDesc + " = " + newTotalSheets + "张)");

                List<StockOutItem> items = new ArrayList<>();
                StockOutItem item = new StockOutItem();
                item.setGoodsId(newPaperGoodsId);
                item.setQuantity(newTotalSheets);
                items.add(item);
                stockOut.setItemList(items);
                stockOutService.insertEduStockOut(stockOut);

                // 4. 回写新出库单ID和新耗纸量
                eduPrintRecord.setOutId(stockOut.getOutId());
                eduPrintRecord.setTotalPages(newTotalSheets);
                eduPrintRecord.setPaperGoodsId(newPaperGoodsId);
                eduPrintRecord.setPrintCount(newPrintCount);
                eduPrintRecord.setPageCount(newPageCount);
                eduPrintRecord.setPrintSide(newPrintSide);
            }
            else
            {
                eduPrintRecord.setTotalPages(newTotalSheets);
            }
        }

        eduPrintRecord.setUpdateTime(DateUtils.getNowDate());
        if (eduPrintRecord.getAttachment() != null)
        {
            eduPrintRecord.setAttachment(normalizeAttachmentForStorage(eduPrintRecord.getAttachment()));
        }
        if (eduPrintRecord.getClassId() != null && eduPrintRecord.getClassId() > 0 && eduClassMapper != null && StringUtils.isEmpty(eduPrintRecord.getClassName()))
        {
            EduClass ec = eduClassMapper.selectEduClassByClassId(eduPrintRecord.getClassId());
            if (ec != null)
            {
                eduPrintRecord.setClassName(ec.getClassName());
                if (StringUtils.isEmpty(eduPrintRecord.getGrade()) && StringUtils.isNotEmpty(ec.getGrade()))
                {
                    eduPrintRecord.setGrade(ec.getGrade());
                }
            }
        }
        return eduPrintRecordMapper.updateEduPrintRecord(eduPrintRecord);
    }

    /**
     * 作废印刷登记（同步作废关联耗材出库单并回退库存）
     * 
     * @param printId 印刷登记主键
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cancelEduPrintRecord(Long printId)
    {
        EduPrintRecord record = eduPrintRecordMapper.selectEduPrintRecordByPrintId(printId);
        if (record == null)
        {
            throw new ServiceException("印刷登记记录不存在！");
        }
        if ("2".equals(record.getStatus()))
        {
            throw new ServiceException("该印刷登记已作废，请勿重复操作！");
        }
        if (isHistoricalBaselinePrintRecord(record))
        {
            throw new ServiceException("该印刷登记属于2026-10-14历史基准数据，实物库存已重新盘点锁定，禁止通过日常接口作废！如需调整请走专项运维核查流程。");
        }

        // 同步作废关联的出库单，库存自动回退
        if (record.getOutId() != null)
        {
            stockOutService.cancelEduStockOut(record.getOutId());
        }

        EduPrintRecord updateObj = new EduPrintRecord();
        updateObj.setPrintId(printId);
        updateObj.setStatus("2"); // 2-已作废
        updateObj.setUpdateTime(DateUtils.getNowDate());
        return eduPrintRecordMapper.updateEduPrintRecord(updateObj);
    }

    /**
     * 批量完成印刷登记（将选中记录标记为已完成，不改动库存）
     * 
     * @param printIds 需要完成的印刷登记主键集合
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int completeEduPrintRecordByPrintIds(Long[] printIds)
    {
        int count = 0;
        if (printIds != null)
        {
            for (Long printId : printIds)
            {
                EduPrintRecord record = eduPrintRecordMapper.selectEduPrintRecordByPrintId(printId);
                if (record == null || "2".equals(record.getStatus()))
                {
                    // 不存在或已作废的记录跳过
                    continue;
                }
                EduPrintRecord updateObj = new EduPrintRecord();
                updateObj.setPrintId(printId);
                updateObj.setStatus("1"); // 1-已完成
                updateObj.setUpdateTime(DateUtils.getNowDate());
                count += eduPrintRecordMapper.updateEduPrintRecord(updateObj);
            }
        }
        return count;
    }

    /**
     * 批量作废印刷登记（同步作废关联耗材出库单并回退库存）
     * 
     * @param printIds 需要作废的印刷登记主键集合
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int cancelEduPrintRecordByPrintIds(Long[] printIds)
    {
        int count = 0;
        if (printIds != null)
        {
            for (Long printId : printIds)
            {
                EduPrintRecord record = eduPrintRecordMapper.selectEduPrintRecordByPrintId(printId);
                if (record == null || "2".equals(record.getStatus()))
                {
                    // 不存在或已作废的记录跳过
                    continue;
                }
                if (record.getOutId() != null)
                {
                    stockOutService.cancelEduStockOut(record.getOutId());
                }
                EduPrintRecord updateObj = new EduPrintRecord();
                updateObj.setPrintId(printId);
                updateObj.setStatus("2"); // 2-已作废
                updateObj.setUpdateTime(DateUtils.getNowDate());
                count += eduPrintRecordMapper.updateEduPrintRecord(updateObj);
            }
        }
        return count;
    }

    /**
     * 记录印刷错误（创建错误出库单扣减库存，回写 error_count/error_out_id）
     *
     * @param eduPrintRecord 包含 printId、errorCount、errorRemark
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int recordPrintError(EduPrintRecord eduPrintRecord)
    {
        EduPrintRecord old = eduPrintRecordMapper.selectEduPrintRecordByPrintId(eduPrintRecord.getPrintId());
        if (old == null)
        {
            throw new ServiceException("印刷登记记录不存在！");
        }
        if ("2".equals(old.getStatus()))
        {
            throw new ServiceException("该印刷登记已作废，不能记录印刷错误！");
        }

        Long errorCount = eduPrintRecord.getErrorCount();
        if (errorCount == null || errorCount <= 0)
        {
            throw new ServiceException("印刷错误张数必须大于0！");
        }

        // 若已有错误出库单，先作废回退库存（允许多次修正错误数量）
        if (old.getErrorOutId() != null)
        {
            try
            {
                stockOutService.cancelEduStockOut(old.getErrorOutId());
            }
            catch (Exception e)
            {
                // 忽略已作废的情况
            }
        }

        // 校验库存（用同一纸张类型，错误张数单独扣减）
        Long paperGoodsId = old.getPaperGoodsId();
        StockGoods paperGoods = stockGoodsMapper.selectEduGoodsByGoodsId(paperGoodsId);
        if (paperGoods == null)
        {
            throw new ServiceException("关联的用纸物品不存在！");
        }
        long currentStock = paperGoods.getStockNum() == null ? 0L : paperGoods.getStockNum();
        long conversionRate = paperGoods.getConversionRate() == null ? 0L : paperGoods.getConversionRate();
        long remainSheets = paperGoods.getRemainSheets() == null ? 0L : paperGoods.getRemainSheets();
        long totalStockNum = currentStock * conversionRate + remainSheets;
        if (totalStockNum < errorCount)
        {
            throw new ServiceException("用纸【" + paperGoods.getGoodsName() + "】库存不足，当前库存为 " + totalStockNum
                    + " 张，本次印刷错误需扣减 " + errorCount + " 张！");
        }

        // 创建错误出库单
        String receiver = resolveApplicantReceiver(old.getTeacherName(), old.getStudentName());
        String op = StringUtils.isNotEmpty(eduPrintRecord.getOperator()) ? eduPrintRecord.getOperator() : old.getOperator();
        String errorRemark = StringUtils.isNotEmpty(eduPrintRecord.getErrorRemark()) ? eduPrintRecord.getErrorRemark() : "";

        StockOut stockOut = new StockOut();
        stockOut.setOutType("3");
        stockOut.setReceiver(receiver);
        stockOut.setOperator(op);
        stockOut.setOutTime(DateUtils.getNowDate());
        stockOut.setRemark("关联印刷登记【" + old.getPrintName() + "】印刷错误损耗 " + errorCount + " 张"
                + (StringUtils.isNotEmpty(errorRemark) ? "，原因：" + errorRemark : ""));

        List<StockOutItem> items = new ArrayList<>();
        StockOutItem item = new StockOutItem();
        item.setGoodsId(paperGoodsId);
        item.setQuantity(errorCount);
        items.add(item);
        stockOut.setItemList(items);
        stockOutService.insertEduStockOut(stockOut);

        // 回写错误统计字段
        EduPrintRecord updateObj = new EduPrintRecord();
        updateObj.setPrintId(eduPrintRecord.getPrintId());
        updateObj.setErrorCount(errorCount);
        updateObj.setErrorRemark(errorRemark);
        updateObj.setErrorOutId(stockOut.getOutId());
        updateObj.setUpdateTime(DateUtils.getNowDate());
        return eduPrintRecordMapper.updateEduPrintRecord(updateObj);
    }

    /**
     * 批量删除印刷登记（级联删除关联出库单并自动回退库存）
     * 
     * @param printIds 需要删除的印刷登记主键
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteEduPrintRecordByPrintIds(Long[] printIds)
    {
        if (printIds != null && printIds.length > 0)
        {
            for (Long printId : printIds)
            {
                deleteEduPrintRecordByPrintId(printId);
            }
            return printIds.length;
        }
        return 0;
    }

    /**
     * 删除印刷登记信息（级联删除关联出库单并自动回退库存）
     * 
     * @param printId 印刷登记主键
     * @return 结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteEduPrintRecordByPrintId(Long printId)
    {
        EduPrintRecord record = eduPrintRecordMapper.selectEduPrintRecordByPrintId(printId);
        if (record != null && isHistoricalBaselinePrintRecord(record))
        {
            throw new ServiceException("该印刷登记【" + record.getPrintName() + "】属于历史基准锁定数据，禁止直接删除！");
        }
        if (record != null && record.getOutId() != null)
        {
            try
            {
                // 级联处理关联出库单（若未作废自动先作废回退库存，并置为删除）
                stockOutService.deleteEduStockOutByOutId(record.getOutId());
            }
            catch (Exception e)
            {
                throw new ServiceException("删除印刷登记失败，关联出库单联动处理异常: " + e.getMessage());
            }
        }
        return eduPrintRecordMapper.deleteEduPrintRecordByPrintId(printId);
    }

    /**
     * 判断是否属于基准锁定范围内的历史文印记录
     */
    private boolean isHistoricalBaselinePrintRecord(EduPrintRecord record)
    {
        if (record == null || record.getPrintId() == null)
        {
            return false;
        }
        Long maxPrintId = 1110L;
        if (configService != null)
        {
            String val = configService.selectConfigByKey("edu.stock.baseline.maxPrintId");
            if (StringUtils.isNotEmpty(val))
            {
                try
                {
                    maxPrintId = Long.parseLong(val.trim());
                }
                catch (Exception ignored) {}
            }
        }
        return record.getPrintId() <= maxPrintId;
    }

    /**
     * 获取文印统计报表数据
     */
    @Override
    public com.doupi.edu.domain.vo.EduPrintReportVo getPrintReport(EduPrintRecord eduPrintRecord)
    {
        com.doupi.edu.domain.vo.EduPrintReportVo vo = new com.doupi.edu.domain.vo.EduPrintReportVo();
        
        // 1. 概览汇总
        java.util.Map<String, Object> summary = eduPrintRecordMapper.selectPrintSummary(eduPrintRecord);
        if (summary == null)
        {
            summary = new java.util.HashMap<>();
            summary.put("totalJobs", 0);
            summary.put("totalPrintCount", 0);
            summary.put("totalPages", 0);
            summary.put("completedJobs", 0);
            summary.put("completedPrintCount", 0);
            summary.put("completedPages", 0);
            summary.put("pendingJobs", 0);
            summary.put("pendingPrintCount", 0);
            summary.put("pendingPages", 0);
            summary.put("cancelledJobs", 0);
            summary.put("cancelledPages", 0);
        }
        long totalPages = summary.get("totalPages") != null ? ((Number) summary.get("totalPages")).longValue() : 0L;
        long completedPages = summary.get("completedPages") != null ? ((Number) summary.get("completedPages")).longValue() : totalPages;
        double unitPrice = 0.06;
        double sheetsPerReam = 500.0;
        if (configService != null)
        {
            String priceStr = configService.selectConfigByKey("edu.print.paperPricePerSheet");
            if (StringUtils.isNotEmpty(priceStr))
            {
                try { unitPrice = Double.parseDouble(priceStr); } catch (Exception ignored) {}
            }
            String reamStr = configService.selectConfigByKey("edu.print.sheetsPerReam");
            if (StringUtils.isNotEmpty(reamStr))
            {
                try { sheetsPerReam = Double.parseDouble(reamStr); } catch (Exception ignored) {}
            }
        }
        double reams = Math.round((completedPages / sheetsPerReam) * 10.0) / 10.0;
        double totalCost = Math.round(completedPages * unitPrice * 100.0) / 100.0;
        summary.put("unitPrice", unitPrice);
        summary.put("sheetsPerReam", sheetsPerReam);
        summary.put("totalReams", reams);
        summary.put("totalCost", totalCost);
        vo.setSummary(summary);

        // 2. 纸张类型分布
        java.util.List<java.util.Map<String, Object>> paperStats = eduPrintRecordMapper.selectPaperTypeStats(eduPrintRecord);
        vo.setPaperTypeStats(paperStats != null ? paperStats : java.util.Collections.emptyList());

        // 3. 各年级文印分布
        java.util.List<java.util.Map<String, Object>> gradeStats = eduPrintRecordMapper.selectGradePrintStats(eduPrintRecord);
        vo.setGradeStats(gradeStats != null ? gradeStats : java.util.Collections.emptyList());

        // 4. 教师文印排行
        java.util.List<java.util.Map<String, Object>> teacherStats = eduPrintRecordMapper.selectTeacherPrintStats(eduPrintRecord);
        vo.setTeacherStats(teacherStats != null ? teacherStats : java.util.Collections.emptyList());

        // 5. 月度走势
        java.util.List<java.util.Map<String, Object>> monthly = eduPrintRecordMapper.selectMonthlyPrintStats();
        vo.setMonthlyTrends(monthly != null ? monthly : java.util.Collections.emptyList());

        return vo;
    }

    /**
     * 规范化入库附件地址：
     * 1. 过滤微信导出目录本地相对路径（如 files/file_...），避免未上传的本地路径污染数据库；
     * 2. 将历史 IP/HTTP 本站附件地址统一规范为 https://doupi.cloud/profile/...。
     */
    private static String normalizeAttachmentForStorage(String rawAttachment)
    {
        if (StringUtils.isEmpty(rawAttachment))
        {
            return rawAttachment;
        }
        String trimmed = rawAttachment.trim();
        if (trimmed.isEmpty())
        {
            return "";
        }
        String lower = trimmed.toLowerCase();
        if (lower.startsWith("http://doupi.cloud/profile/")
                || lower.startsWith("http://www.doupi.cloud/profile/")
                || lower.startsWith("http://101.43.58.160/profile/")
                || lower.startsWith("https://101.43.58.160/profile/"))
        {
            int profileIdx = lower.indexOf("/profile/");
            return "https://doupi.cloud" + trimmed.substring(profileIdx);
        }
        if (lower.startsWith("http://") || lower.startsWith("https://") || trimmed.startsWith("/profile/"))
        {
            return trimmed;
        }
        // 非 URL 的相对路径（如 files/file_...）不可对外访问，禁止写入附件字段
        return "";
    }

    private static boolean hasValidTeacherId(Long teacherId)
    {
        return teacherId != null && teacherId > 0L;
    }

    private static String normalizeStudentName(String rawStudentName)
    {
        if (rawStudentName == null)
        {
            return null;
        }
        String trimmed = rawStudentName.trim();
        if (trimmed.length() > 100)
        {
            throw new ServiceException("申请学生姓名不能超过100个字符！");
        }
        return trimmed;
    }

    private static String resolveApplicantReceiver(String teacherName, String studentName)
    {
        if (StringUtils.isNotEmpty(teacherName) && StringUtils.isNotEmpty(teacherName.trim()))
        {
            String t = teacherName.trim();
            return t.length() > 50 ? t.substring(0, 50) : t;
        }
        if (StringUtils.isNotEmpty(studentName) && StringUtils.isNotEmpty(studentName.trim()))
        {
            String label = "学生：" + studentName.trim();
            return label.length() > 50 ? label.substring(0, 50) : label;
        }
        return "文印登记";
    }
}
