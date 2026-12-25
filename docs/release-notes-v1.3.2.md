# PowerFocus v1.3.2（修复 GitHub API 403 限流导致检查更新失败）

versionCode: 1302

## 本版修复

- **自动绕过 GitHub API 匿名限流（HTTP 403 / 429）**：在校园网、运营商共享 NAT 或共享代理出口下 `api.github.com` 达到 60 次/小时限流时，自动切换至免 API 限流的 GitHub 官方网页 Release 通道（`github.com/.../releases/latest` 与 `expanded_assets`），保持与原流程同等严格的包名、版本号及官方长期签名证书校验。
- **更清晰的更新报错提示**：区分 GitHub API 限流、连接超时与域名解析失败，不再笼统提示「离线或网络受限」；支持在「配置更新源」中直接粘贴 GitHub 仓库主页 URL。
