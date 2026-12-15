-- 仅用于升级已有的单体库。先备份，在目标库执行一次，勿和新库建表脚本重复执行。
-- 每个 ALTER 独立提交。升级前暂停写入。
ALTER TABLE app
    ADD COLUMN currentVersionId BIGINT NULL,
    ADD COLUMN deployedVersionId BIGINT NULL,
    ADD COLUMN activeOperationId BIGINT NULL;
ALTER TABLE chat_history
    MODIFY COLUMN message MEDIUMTEXT NOT NULL COMMENT '消息',
    ADD COLUMN operationId BIGINT NULL,
    ADD INDEX idx_chat_operation (appId, operationId, id);

CREATE TABLE IF NOT EXISTS app_version_operation (
    id BIGINT NOT NULL PRIMARY KEY,
    appId BIGINT NOT NULL,
    requestId VARCHAR(72) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    requestHash CHAR(64) NOT NULL,
    actorId BIGINT NOT NULL,
    kind VARCHAR(16) NOT NULL,
    expectedVersionId BIGINT NULL,
    targetVersionId BIGINT NULL,
    state VARCHAR(16) NOT NULL,
    leaseUntil DATETIME(3) NOT NULL,
    pendingSnapshotKey CHAR(64) NULL,
    resultVersionId BIGINT NULL,
    errorCode INT NULL,
    createTime DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updateTime DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_operation_request (appId, requestId),
    INDEX idx_operation_lease (state, leaseUntil),
    INDEX idx_operation_cleanup (state, updateTime)
) COMMENT '应用操作和幂等结果' DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS app_version (
    id BIGINT NOT NULL PRIMARY KEY,
    appId BIGINT NOT NULL,
    versionNo INT NOT NULL,
    operationId BIGINT NOT NULL,
    kind VARCHAR(16) NOT NULL,
    previousVersionId BIGINT NULL,
    restoredFromVersionId BIGINT NULL,
    snapshotKey CHAR(64) NOT NULL,
    codeGenType VARCHAR(32) NOT NULL,
    title VARCHAR(160) NOT NULL,
    createdBy BIGINT NOT NULL,
    createTime DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_version_number (appId, versionNo),
    UNIQUE KEY uk_version_operation (operationId),
    INDEX idx_snapshot_key (appId, snapshotKey)
) COMMENT '已成功提交的不可变应用版本' DEFAULT CHARSET=utf8mb4;
