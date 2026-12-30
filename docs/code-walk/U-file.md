# U · 文件对象存储

> 课表第 6 堂。上传文件，供素材和调试 multipart 引用。没有独立文件业务表。

## 过完应能回答

1. 上传成功后，路径写进哪段 JSON？  
2. 本机 / RustFS / 七牛在哪切换？失败时会不会自动换后端？  
3. 前端会不会直连对象存储？

## 拥有的事实

无文件表。业务引用的是字符串路径：

- 本机：`/profile/upload/...`  
- 对象存储：完整 URL  

素材 file 值形状：`{ type, fileName, storagePath, objectKey }`。

配置权威：`qualitest.storage.type` ∈ `LOCAL | RUSTFS | QINIU`（空则 RUSTFS）。选定后端失败就抛错。对象键由 [ObjectKeyBuilder.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/ObjectKeyBuilder.java) 生成：`{bizType}/{yyyyMMdd}/{uuid}_{safeName}`。

## 走读路径

**必读**

1. [CommonController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/common/CommonController.java)（`/common/upload`）
2. [FileStorageService.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/FileStorageService.java)
3. [FileHandler.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/FileHandler.java)
4. [StorageType.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/StorageType.java)
5. [LocalFileHandler.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/LocalFileHandler.java)
6. [RustfsFileHandler.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/RustfsFileHandler.java)
7. [QiniuFileHandler.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/QiniuFileHandler.java)
8. [StorageProperties.java](../../qualitest-system/src/main/java/com/qualitest/file/config/StorageProperties.java)
9. [upload.js](../../qualitest-ui/apps/web/src/api/common/upload.js)

**扫一眼**

- [ObjectKeyBuilder.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/ObjectKeyBuilder.java)、[UploadResult.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/UploadResult.java)
- [application-dev.yml](../../qualitest-admin/src/main/resources/application-dev.yml) 的 `qualitest.storage` / `qualitest.profile` / rustfs / qiniu
- [ResourcesConfig.java](../../qualitest-framework/src/main/java/com/qualitest/framework/config/ResourcesConfig.java)：`/profile/**` 映射本机目录
- [DebugKvSheet.vue](../../qualitest-ui/apps/web/src/views/project/testProject/components/DebugKvSheet.vue)：调试台 file 行上传
- [TestProjectAssetServiceImpl.java](../../qualitest-system/src/main/java/com/qualitest/project/service/impl/TestProjectAssetServiceImpl.java)：按 `objectKey` 清孤儿文件
- 头像：[SysProfileController.java](../../qualitest-admin/src/main/java/com/qualitest/web/controller/system/SysProfileController.java) 走同一 [FileStorageService.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/FileStorageService.java)

**先跳过**

- `GET /common/mcpAgentGuides`（同 Controller，属 S）
- HTML 报告落盘

前端只调 `/common/upload`，密钥留在服务端。

## 主流程

1. 浏览器 `FormData` POST `/common/upload`。  
2. `FileStorageService.upload`（bizType=`common`）。  
3. 校验扩展名，按配置选 [FileHandler.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/FileHandler.java)。  
4. 生成对象键并上传。  
5. 返回 `url` / `storagePath` / `objectKey`。  
6. 素材保存时把这些字段写入 `asset_variables`。

## 交界

- **J**：素材 file 行；替换后清孤儿  
- **F / T**：调试 form-data 文件走同一上传  
- **M**：跑流按 `storagePath` 读盘组 multipart

## 维护时先查

| 改动 | 先打开 |
|---|---|
| 新存储后端 | 实现 [FileHandler.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/FileHandler.java) 并登记 [StorageType.java](../../qualitest-system/src/main/java/com/qualitest/file/storage/StorageType.java) |
| 改路径形态 | 素材 JSON、清理逻辑、跑流读盘 |
| 上传成功但页面没路径 | 前端读的是 `storagePath` |

## 减复杂度

- **留**：无文件表，路径写进业务 JSON；三后端用 Handler 切换。  
  文件本身没有独立业务对象，权威在素材、接口、步骤里的路径字符串。再加一张文件表，上传、引用、清理要同步两处。存储后端是「磁盘还是对象存储」这一个问题的实现切换。

- **收**：上传返回字段与前端读取字段保持一套名字（现在前端认 `storagePath`）。  
  一边返回 `path`、一边读 `storagePath`，页面会显示上传成功却没有路径。

- 总表见 [Y-simplify.md](./Y-simplify.md)。

## 对照文档

- [assets.md](../assets.md)

## 自测

- [ ] 能说出三种存储如何被选中  
- [ ] 知道业务表里存的是路径字符串  
- [ ] 知道前端不直连对象存储
