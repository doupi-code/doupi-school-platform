-- 增量迁移脚本：初始化文印登记快捷选项系统字典
-- 1. edu_print_purpose：用途与备注快捷选择标签（课件、个辅等）
-- 2. edu_print_count_preset：常用印刷份数快捷选项（备课 2份、单班 45份等）
-- 管理员可在「系统管理 -> 字典管理」或文印登记弹窗「配置」入口中自由增删改排序
-- 幂等执行：如已存在同名 dict_type 或 dict_value 则跳过

-- ==================== 1. 文印用途快捷选项 ====================
INSERT INTO `sys_dict_type` (`dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT '文印用途快捷选项', 'edu_print_purpose', '0', 'admin', NOW(), '文印登记「用途与备注」快捷选择标签（如课件、个辅等）'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_type` WHERE `dict_type` = 'edu_print_purpose');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 10, '课件', '课件', 'edu_print_purpose', 'N', '0', 'admin', NOW(), '文印常用用途'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_purpose' AND `dict_value` = '课件');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 20, '个辅', '个辅', 'edu_print_purpose', 'N', '0', 'admin', NOW(), '文印常用用途'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_purpose' AND `dict_value` = '个辅');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 30, '试卷', '试卷', 'edu_print_purpose', 'N', '0', 'admin', NOW(), '文印常用用途'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_purpose' AND `dict_value` = '试卷');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 40, '练习作业', '练习作业', 'edu_print_purpose', 'N', '0', 'admin', NOW(), '文印常用用途'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_purpose' AND `dict_value` = '练习作业');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 50, '教研资料', '教研资料', 'edu_print_purpose', 'N', '0', 'admin', NOW(), '文印常用用途'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_purpose' AND `dict_value` = '教研资料');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 60, '班级周报', '班级周报', 'edu_print_purpose', 'N', '0', 'admin', NOW(), '文印常用用途'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_purpose' AND `dict_value` = '班级周报');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 70, '复习提纲', '复习提纲', 'edu_print_purpose', 'N', '0', 'admin', NOW(), '文印常用用途'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_purpose' AND `dict_value` = '复习提纲');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 80, '行政通知', '行政通知', 'edu_print_purpose', 'N', '0', 'admin', NOW(), '文印常用用途'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_purpose' AND `dict_value` = '行政通知');

-- ==================== 2. 文印常用印刷份数 ====================
INSERT INTO `sys_dict_type` (`dict_name`, `dict_type`, `status`, `create_by`, `create_time`, `remark`)
SELECT '文印常用印刷份数', 'edu_print_count_preset', '0', 'admin', NOW(), '文印登记「印刷份数」快捷选项（标签为展示名称，键值为份数正整数）'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_type` WHERE `dict_type` = 'edu_print_count_preset');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 10, '备课 2份', '2', 'edu_print_count_preset', 'N', '0', 'admin', NOW(), '文印常用份数'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_count_preset' AND `dict_value` = '2');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 20, '单班 45份', '45', 'edu_print_count_preset', 'N', '0', 'admin', NOW(), '文印常用份数'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_count_preset' AND `dict_value` = '45');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 30, '两班 90份', '90', 'edu_print_count_preset', 'N', '0', 'admin', NOW(), '文印常用份数'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_count_preset' AND `dict_value` = '90');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 40, '年级 160份', '160', 'edu_print_count_preset', 'N', '0', 'admin', NOW(), '文印常用份数'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_count_preset' AND `dict_value` = '160');

INSERT INTO `sys_dict_data` (`dict_sort`, `dict_label`, `dict_value`, `dict_type`, `is_default`, `status`, `create_by`, `create_time`, `remark`)
SELECT 50, '大年级 320份', '320', 'edu_print_count_preset', 'N', '0', 'admin', NOW(), '文印常用份数'
WHERE NOT EXISTS (SELECT 1 FROM `sys_dict_data` WHERE `dict_type` = 'edu_print_count_preset' AND `dict_value` = '320');
