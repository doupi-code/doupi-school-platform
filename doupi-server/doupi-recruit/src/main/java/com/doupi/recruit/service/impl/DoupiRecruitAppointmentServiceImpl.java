package com.doupi.recruit.service.impl;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.doupi.common.utils.DateUtils;
import com.doupi.common.utils.StringUtils;
import com.doupi.recruit.domain.DoupiRecruitAppointment;
import com.doupi.recruit.mapper.DoupiRecruitAppointmentMapper;
import com.doupi.recruit.service.IDoupiRecruitAppointmentService;

/**
 * 访校预约Service业务层处理
 * 
 * @author doupi
 */
@Service
public class DoupiRecruitAppointmentServiceImpl implements IDoupiRecruitAppointmentService 
{
    @Autowired
    private DoupiRecruitAppointmentMapper appointmentMapper;
    @Autowired
    private com.doupi.recruit.service.RecruitLegacyWriteService legacyWrites;

    @Override
    @org.springframework.transaction.annotation.Transactional
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentById(Long appointmentId)
    {
        legacyWrites.requireRead(appointmentId,"recruit:appointment:query");
        return appointmentMapper.selectDoupiRecruitAppointmentById(appointmentId);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentByNo(String appointmentNo)
    {
        legacyWrites.staff("recruit:appointment:query");
        var row=appointmentMapper.selectDoupiRecruitAppointmentByNo(appointmentNo);
        if(row!=null) legacyWrites.requireRead(row.getAppointmentId(),"recruit:appointment:query");
        return row;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public DoupiRecruitAppointment selectDoupiRecruitAppointmentByCheckInCode(String checkInCode)
    {
        legacyWrites.staff("recruit:verify:edit");
        var row=appointmentMapper.selectDoupiRecruitAppointmentByCheckInCode(checkInCode);
        if(row!=null) legacyWrites.requireRead(row.getAppointmentId(),"recruit:verify:edit");
        return row;
    }

    @Override
    public List<DoupiRecruitAppointment> selectDoupiRecruitAppointmentList(DoupiRecruitAppointment appointment)
    {
        var page=com.github.pagehelper.PageHelper.getLocalPage();
        com.github.pagehelper.PageHelper.clearPage();
        appointment.getParams().putAll(legacyWrites.readScope("recruit:appointment:list"));
        if(page!=null) com.github.pagehelper.PageHelper.setLocalPage(page);
        return appointmentMapper.selectDoupiRecruitAppointmentList(appointment);
    }

    @Override
    public int insertDoupiRecruitAppointment(DoupiRecruitAppointment appointment)
    {
        throw new com.doupi.common.exception.ServiceException("旧预约写入口已停用；本人预约请使用新版入口，员工办理待 MINI-05 接入", 409);
    }

    @Override
    public int updateDoupiRecruitAppointment(DoupiRecruitAppointment appointment)
    {
        return legacyWrites.update(appointment);
    }

    @Override
    public int deleteDoupiRecruitAppointmentByIds(Long[] appointmentIds)
    {
        throw new com.doupi.common.exception.ServiceException("旧预约写入口已停用；本人预约请使用新版入口，员工办理待 MINI-05 接入", 409);
    }

    @Override
    public int deleteDoupiRecruitAppointmentById(Long appointmentId)
    {
        throw new com.doupi.common.exception.ServiceException("旧预约写入口已停用；本人预约请使用新版入口，员工办理待 MINI-05 接入", 409);
    }

    @Override
    public boolean verifyAppointment(String checkInCode, String verifier)
    {
        return legacyWrites.verify(checkInCode);
    }

    @Override
    public Map<String, Object> getDashboardStats()
    {
        Map<String, Object> res = new HashMap<>();
        Map<String,Object> scope=legacyWrites.readScope("recruit:dashboard:view");
        List<Map<String, Object>> statusStats = appointmentMapper.countByStatus(scope);
        List<Map<String, Object>> gradeStats = appointmentMapper.countByGrade(scope);
        List<Map<String, Object>> dateStats = appointmentMapper.countByVisitDate(null, null, scope);

        long totalCount = 0;
        long verifiedCount = 0;
        long pendingCount = 0;

        for (Map<String, Object> map : statusStats)
        {
            String st = (String) map.get("status");
            long cnt = ((Number) map.get("total")).longValue();
            totalCount += cnt;
            if ("VERIFIED".equalsIgnoreCase(st)) { verifiedCount += cnt; }
            if ("PENDING".equalsIgnoreCase(st)) { pendingCount += cnt; }
        }

        res.put("totalCount", totalCount);
        res.put("verifiedCount", verifiedCount);
        res.put("pendingCount", pendingCount);
        res.put("statusStats", statusStats);
        res.put("gradeStats", gradeStats);
        res.put("dateStats", dateStats);
        return res;
    }
}
