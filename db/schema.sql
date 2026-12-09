-- =====================================================================
--  回声台 EchoDesk · 完整建库脚本（建库 + 三张表 + 索引 + 约束）
--
--  适用：MySQL 8.0+（8.0.16 起 CHECK 约束真正生效；5.7 会忽略 CHECK，其余照常）
--  执行：mysql -u root -p < db/schema.sql
--        或在客户端里：SOURCE db/schema.sql;
--  幂等：CREATE DATABASE / CREATE TABLE 均带 IF NOT EXISTS，可重复执行，
--        不会删除任何已有数据，也不会覆盖已有表结构。
--
--  说明：
--    1) 本脚本只建结构，不含任何数据。跑完后 users 表是空的，无法登录，
--       需要自行写入账号（见文件末尾的注释示例），或改由其它方式导入。
--    2) 库名 employee_question 与 application.yml 的 ${DB_NAME:employee_question}
--       默认值一致；若你改了 DB_NAME，请同步修改下面两行。
--    3) 本脚本面向全新库。若库里已有旧结构的表，IF NOT EXISTS 不会帮你升级约束，
--       那种情况请先备份、再重建。
--
--  版本：v2.0    日期：2026-12-09（合并原 01~04 四个脚本，含 cancelled/released 等最终约束）
-- =====================================================================

CREATE DATABASE IF NOT EXISTS employee_question
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE employee_question;

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. users：使用者（员工 / 技术支持 / 预留管理员）
--    员工与技术支持共用一张身份表，角色由 role 区分，避免外键多态
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
    user_id    VARCHAR(32)  NOT NULL                       COMMENT '账号，演示环境直接用它登录',
    name       VARCHAR(64)  NOT NULL                       COMMENT '姓名',
    dept       VARCHAR(64)  NOT NULL DEFAULT ''            COMMENT '部门，仅用于展示',
    role       VARCHAR(16)  NOT NULL                       COMMENT '角色：employee/agent/admin',
    created_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (user_id),
    KEY idx_users_role (role),
    CONSTRAINT ck_users_role CHECK (role IN ('employee', 'agent', 'admin'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '使用者';

-- ---------------------------------------------------------------------
-- 2. tickets：反馈主表
--    content 为原文，入库后不再改写；分类与状态可在其上修正
--    request_id 唯一索引是幂等性的唯一防线，不依赖应用层判重
--
--    状态机：pending（待处理，assignee 为空即"未认领"）
--            → in_progress（处理中）→ completed（已完成）
--            pending 可被提交人撤销为 cancelled
--            任何已认领阶段都可"放回"，回到 pending 且 assignee 置空
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tickets (
    id                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '自增主键',
    request_id          VARCHAR(64)  NOT NULL                COMMENT '提交方生成的幂等编号',
    content             TEXT         NOT NULL                COMMENT '反馈原文，入库后不可修改',
    content_normalized  TEXT         NOT NULL                COMMENT '归一化原文，仅用于幂等比对',
    submitter_id        VARCHAR(32)  NOT NULL                COMMENT '提交者 user_id',
    category            VARCHAR(32)  NOT NULL                COMMENT '分类：system_fault 等五类',
    category_source     VARCHAR(16)  NOT NULL                COMMENT '判定来源：rule/model/manual/fallback',
    category_confidence DECIMAL(3,2) NULL                    COMMENT '置信度 0.00-1.00，人工修正后为 NULL',
    category_evidence   VARCHAR(512) NOT NULL DEFAULT ''     COMMENT '命中片段 JSON 数组，仅摘自原文',
    needs_review        TINYINT(1)   NOT NULL DEFAULT 0      COMMENT '是否需要人工确认分类',
    status              VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT '状态：pending/in_progress/completed/cancelled',
    assignee_id         VARCHAR(32)  NULL                    COMMENT '处理人 user_id，未认领为 NULL',
    `source`            VARCHAR(16)  NOT NULL DEFAULT 'web'  COMMENT '来源渠道：web/im/email/api',
    version             BIGINT       NOT NULL DEFAULT 1      COMMENT '乐观锁版本号，每次变更 +1',
    created_at          DATETIME(3)  NOT NULL                COMMENT '提交时间',
    updated_at          DATETIME(3)  NOT NULL                COMMENT '最后变更时间',
    claimed_at          DATETIME(3)  NULL                    COMMENT '认领时间',
    completed_at        DATETIME(3)  NULL                    COMMENT '完成时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tickets_request_id (request_id),
    KEY idx_tickets_status_created (status, created_at),
    KEY idx_tickets_submitter_created (submitter_id, created_at),
    KEY idx_tickets_assignee (assignee_id),
    KEY idx_tickets_category (category),
    KEY idx_tickets_review (needs_review, created_at),
    CONSTRAINT fk_tickets_submitter FOREIGN KEY (submitter_id) REFERENCES users (user_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_tickets_assignee  FOREIGN KEY (assignee_id)  REFERENCES users (user_id) ON DELETE SET NULL ON UPDATE CASCADE,
    CONSTRAINT ck_tickets_category CHECK (category IN ('system_fault', 'permission_request', 'feature_request', 'usage_question', 'to_be_confirmed')),
    CONSTRAINT ck_tickets_status CHECK (status IN ('pending', 'in_progress', 'completed', 'cancelled')),
    CONSTRAINT ck_tickets_source_rule CHECK (category_source IN ('rule', 'model', 'manual', 'fallback')),
    CONSTRAINT ck_tickets_confidence CHECK (category_confidence IS NULL OR (category_confidence >= 0 AND category_confidence <= 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '反馈工单';

-- ---------------------------------------------------------------------
-- 3. ticket_events：变更记录
--    同时承载审计（谁改了什么）与业务内容（处理结论、内部备注）
--    visibility=internal 的记录不对提交者返回
--
--    event_type 说明：
--      created            创建
--      claimed            认领（只占处理人，不改状态）
--      transferred        转交（已下线的转单功能留下的历史记录，保留以求兼容）
--      released           放回未认领
--      cancelled          提交人撤销
--      status_changed     状态流转
--      category_corrected 分类修正
--      note_added         内部备注
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS ticket_events (
    id          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '自增主键',
    ticket_id   BIGINT      NOT NULL                COMMENT '所属工单',
    event_type  VARCHAR(32) NOT NULL                COMMENT 'created/claimed/transferred/released/cancelled/status_changed/category_corrected/note_added',
    from_value  VARCHAR(64) NULL                    COMMENT '变更前值，创建事件为 NULL',
    to_value    VARCHAR(64) NULL                    COMMENT '变更后值',
    operator_id VARCHAR(32) NOT NULL                COMMENT '操作人 user_id',
    note        TEXT        NULL                    COMMENT '处理结论、退回原因、修正原因或备注正文',
    visibility  VARCHAR(16) NOT NULL DEFAULT 'public' COMMENT 'public 提交者可见 / internal 仅处理者可见',
    created_at  DATETIME(3) NOT NULL                COMMENT '发生时间',
    PRIMARY KEY (id),
    KEY idx_events_ticket_created (ticket_id, created_at),
    KEY idx_events_visibility (visibility),
    CONSTRAINT fk_events_ticket   FOREIGN KEY (ticket_id)   REFERENCES tickets (id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_events_operator FOREIGN KEY (operator_id) REFERENCES users (user_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT ck_events_type CHECK (event_type IN ('created', 'claimed', 'transferred', 'released',
                                                     'cancelled', 'status_changed', 'category_corrected', 'note_added')),
    CONSTRAINT ck_events_visibility CHECK (visibility IN ('public', 'internal'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT = '工单变更记录';

-- ---------------------------------------------------------------------
-- 自查：执行完应能看到 3 行，分别是 users / tickets / ticket_events
-- ---------------------------------------------------------------------
SELECT TABLE_NAME AS `表名`, TABLE_COMMENT AS `说明`
  FROM information_schema.TABLES
 WHERE TABLE_SCHEMA = DATABASE()
   AND TABLE_NAME IN ('users', 'tickets', 'ticket_events')
 ORDER BY TABLE_NAME;

-- =====================================================================
--  账号数据（本脚本不插入，按需取用）
--
--  建完表后 users 是空的，前端登录会全部失败。如果你只是想自己把项目跑起来，
--  取消下面 4 行的注释即可得到 1 个员工 + 1 个技术支持：
--
--  INSERT INTO users (user_id, name, dept, role) VALUES
--      ('u1001', '张伟', '市场部', 'employee'),
--      ('u9001', '王强', '信息技术部', 'agent');
--
--  注意：scripts/acceptance.sh 需要 u1001 / u1002 / u9001 / u9002 四个工号，
--  若换成别的账号，请同步修改脚本开头的登录步骤。
-- =====================================================================
