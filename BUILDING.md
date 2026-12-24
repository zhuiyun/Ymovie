# Ymovie Android 构建

使用 JDK 21、Android SDK 37.2 和项目内的 Gradle Wrapper。

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

测试在本地模拟授权、分页、云端写入和日历响应，无需登录 Ducklog。

## 正式签名

在本机的 `~/.gradle/gradle.properties` 或私有环境变量中提供以下四项。密钥和密码请保留在仓库外。

| 名称 | 用途 |
| --- | --- |
| YMOVIE_KEYSTORE | 发布密钥库绝对路径 |
| YMOVIE_KEY_ALIAS | 发布密钥别名 |
| YMOVIE_STORE_PASSWORD | 密钥库密码 |
| YMOVIE_KEY_PASSWORD | 私钥密码 |

```bash
./gradlew --no-configuration-cache :app:assembleRelease
"$ANDROID_HOME/build-tools/37.0.0/apksigner" verify --print-certs app/build/outputs/apk/release/app-release.apk
```

发布前核对证书 SHA-256 与发行渠道要求，并验证已分发版本的覆盖安装。旧包若使用调试签名，更换证书通常无法直接覆盖安装。

## 持续集成

Android 检查会验证缺少发布配置时构建失败、拒绝 Android 调试证书，并用一次性证书构建和核验 Release。该流程只在隔离的工作副本中运行，不上传安装包。
