# 安全说明

## 报告问题

发现安全问题请**不要**开公开 issue，直接发邮件或者在 issue 里说明「想私下沟通」，我们会拉一个不公开的渠道。

## 已知的设计取舍

这些是刻意为之的，不是漏洞：

1. **HTTP 明文**：手表端一般接局域网或自建反代，很多场景没有可信证书。Manifest 里开了 `usesCleartextTraffic`。生产环境请自己套一层 HTTPS 反代，并在「服务器地址」里填 `https://`。
2. **token / ASR key 明文存储**：存在 `config.txt` 和 SharedPreferences 里。手表没有可用的硬件 Keystore，加密了也只是换把锁挂在门上。建议用最小权限、定期轮换的 token。
3. **`debuggable=true`**：为了现场调试（`run-as`、`am start --es`）。发正式版请改 `false` 并换签名。
4. **无证书固定（pinning）**：用户要能随便换服务器，钉死证书就没法用了。

## 不接受的改动

- 在代码里硬编码任何人的服务器地址、token、API key。
- 引入采集用户行为、崩溃上报、设备指纹的 SDK。
- 把 `debuggable` 当作默认发布配置。
