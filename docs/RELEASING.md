# 发布流程

## 1. 改版本号

两处：

- `build.ps1` 顶部 `$VERSION` / `$VCODE`
- `build.sh` 顶部 `VERSION` / `VCODE`

`VCODE` 必须递增，否则手表覆盖安装会报「版本未变」。

## 2. 更新 CHANGELOG

在 `CHANGELOG.md` 顶部加一节，格式：

```markdown
## 1.2.0 — 2026-01-01

### 新增
### 调整
### 修复
```

## 3. 构建

```bash
pwsh -File build.ps1        # 或 ./build.sh
```

确认 `dist/大肥鱼-<版本>.apk` 生成，`apksigner verify` 通过。

## 4. 打 tag

```bash
git tag -a v1.2.0 -m "1.2.0"
git push origin v1.2.0
```

## 5. 写 Release

标题：`v1.2.0`

正文模板：

```markdown
### 这一版改了什么
- 一句话一条，挑用户能感知的说

### 安装
下载下面的 `大肥鱼-1.2.0.apk`，adb 装：
adb install -r 大肥鱼-1.2.0.apk

首次打开会让你填服务器地址和 token；长按左上角标题随时改。

### 注意
- 换签名会导致覆盖安装失败，需要先卸载旧版。
- 仅 Android 8.1+ 手表可用。
```

附件：`dist/大肥鱼-<版本>.apk`。

## 6. 自查（发之前过一遍）

- [ ] 仓库里搜不到任何真实 IP、token、ASR key
- [ ] `Config.java` 默认值为空
- [ ] 截图里没有隐私信息（聊天内容、服务器地址）
- [ ] `CHANGELOG` 与实际改动一致
- [ ] 新装（清数据后）能走到设置面板并连上
