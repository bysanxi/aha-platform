-- 对尚未建立该索引的存量库执行一次，以支持按租户计数及按开始时间、ID 倒序分页。
ALTER TABLE `c_opt_log`
  ADD INDEX `idx_opt_log_tenant_start_id` (`tenant_id`, `start_time`, `id`),
  ALGORITHM=INPLACE,
  LOCK=NONE;
