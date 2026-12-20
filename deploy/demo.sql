-- 仅用于隔离演示库；调用方选择库并在同一连接设置 @demo_hash。任一保留邮箱已存在则整批跳过。
SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci;
SET @demo_hash = CONVERT(IFNULL(@demo_hash,'') USING utf8mb4) COLLATE utf8mb4_bin;
START TRANSACTION;
SET @seed = CHAR_LENGTH(@demo_hash) = 60
    AND @demo_hash REGEXP '^[$]2[aby][$]1[012][$][./A-Za-z0-9]{53}$'
    AND NOT EXISTS (SELECT 1 FROM `user` WHERE email IN (
      'hnu1@demo.invalid','hnu2@demo.invalid','csu1@demo.invalid','csu2@demo.invalid',
      'hunnu1@demo.invalid','hunnu2@demo.invalid'));
INSERT INTO `user` (email,password_hash,nickname,school_code,verify_level,gender)
SELECT CONCAT(LOWER(s.code),v.lv,'@demo.invalid'),@demo_hash,CONCAT('示例',s.code,v.lv),s.code,v.lv,v.lv-1
FROM (SELECT 'HNU' code UNION ALL SELECT 'CSU' UNION ALL SELECT 'HUNNU') s
CROSS JOIN (SELECT 1 lv UNION ALL SELECT 2) v WHERE @seed;
SET @owner = (SELECT id FROM `user` WHERE email='hnu2@demo.invalid' AND @seed);
INSERT INTO gathering (initiator_id,initiator_school,category,title,start_time,end_time,location_name,lat,lng)
SELECT @owner,'HNU','学习','示例自习局',NOW()+INTERVAL 2 DAY,NOW()+INTERVAL 50 HOUR,'示例图书馆',28.18,112.94 WHERE @seed;
SET @gid = LAST_INSERT_ID();
INSERT INTO gathering_member (gathering_id,user_id,role) SELECT @gid,@owner,1 WHERE @seed;
INSERT INTO chat_room (gathering_id) SELECT @gid WHERE @seed;
INSERT INTO post (author_id,gathering_id,content,images_json) SELECT @owner,@gid,'一起自习吧',JSON_ARRAY() WHERE @seed;
COMMIT;
SELECT IF(@seed,'已导入','未导入：散列无效或保留邮箱已存在') AS result;
SET @demo_hash = NULL;
