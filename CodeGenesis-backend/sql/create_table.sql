# 数据库初始化

-- 创建库
create database if not exists codegenesis;

-- 切换库
use codegenesis;

-- 用户表
-- 以下是建表语句

-- 用户表
create table if not exists user
(
    id           bigint auto_increment comment 'id' primary key,
    userAccount  varchar(256)                           not null comment '账号',
    userPassword varchar(512)                           not null comment '密码',
    userName     varchar(256)                           null comment '用户昵称',
    userAvatar   varchar(1024)                          null comment '用户头像',
    userProfile  varchar(512)                           null comment '用户简介',
    userRole     varchar(256) default 'user'            not null comment '用户角色：user/admin',
    editTime     datetime     default CURRENT_TIMESTAMP not null comment '编辑时间',
    createTime   datetime     default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime   datetime     default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete     tinyint      default 0                 not null comment '是否删除',
    UNIQUE KEY uk_userAccount (userAccount),
    INDEX idx_userName (userName)
) comment '用户' collate = utf8mb4_unicode_ci;

-- 应用表
create table if not exists app
(
    id           bigint auto_increment comment 'id' primary key,
    appName      varchar(256)                       null comment '应用名称',
    cover        varchar(512)                       null comment '应用封面',
    initPrompt   text                               null comment '应用初始化的 prompt',
    codeGenType  varchar(64)                        null comment '代码生成类型（枚举）',
    currentVersionId BIGINT NULL,
    deployedVersionId BIGINT NULL,
    activeOperationId BIGINT NULL,
    deployKey    varchar(64)                        null comment '部署标识',
    deployedTime datetime                           null comment '部署时间',
    priority     int      default 0                 not null comment '优先级',
    userId       bigint                             not null comment '创建用户id',
    editTime     datetime default CURRENT_TIMESTAMP not null comment '编辑时间',
    createTime   datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime   datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete     tinyint  default 0                 not null comment '是否删除',
    UNIQUE KEY uk_deployKey (deployKey), -- 确保部署标识唯一
    INDEX idx_appName (appName),         -- 提升基于应用名称的查询性能
    INDEX idx_userId (userId)            -- 提升基于用户 ID 的查询性能
) comment '应用' collate = utf8mb4_unicode_ci;

-- 对话历史表
create table if not exists chat_history
(
    id          bigint auto_increment comment 'id' primary key,
    operationId BIGINT NULL,
    message     mediumtext                               not null comment '消息',
    messageType varchar(32)                        not null comment 'user/ai',
    appId       bigint                             not null comment '应用id',
    userId      bigint                             not null comment '创建用户id',
    createTime  datetime default CURRENT_TIMESTAMP not null comment '创建时间',
    updateTime  datetime default CURRENT_TIMESTAMP not null on update CURRENT_TIMESTAMP comment '更新时间',
    isDelete    tinyint  default 0                 not null comment '是否删除',
    INDEX idx_chat_operation (appId, operationId, id),
    INDEX idx_appId (appId),                       -- 提升基于应用的查询性能
    INDEX idx_createTime (createTime),             -- 提升基于时间的查询性能
    INDEX idx_appId_createTime (appId, createTime) -- 游标查询核心索引
) comment '对话历史' collate = utf8mb4_unicode_ci;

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
