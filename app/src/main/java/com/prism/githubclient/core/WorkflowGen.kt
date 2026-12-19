package com.prism.githubclient.core

/**
 * 内置工作流生成器（纯逻辑，可单测）：按表单生成 GitHub Actions 打包工作流，
 * 模板底本为已验证的单 job 流程（setup-gradle 钉版、构建时签名、Release 发布）。
 *
 * 防不适配：五项签名 Secrets 名字固定与「软件签名」推送的变量一致；
 * 模块目录、APK 输出目录、构建命令由表单注入，目录结构不同的项目改表单即可。
 */

object SigningSecrets {
    val NAMES = listOf(
        "KEYSTORE_BASE64", "KEYSTORE_SHA256", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD",
    )
}

data class WorkflowForm(
    val targetRepo: String = "",
    val branch: String = "main",
    val jdkVersion: String = "17",
    val gradleVersion: String = "8.7",
    val buildCommand: String = "gradle :app:assembleRelease --no-daemon",
    val moduleDir: String = "app",
    val apkDir: String = "app/build/outputs/apk",
    val publishRelease: Boolean = true,
    val releaseName: String = "{repo}-v{version}.apk",
    val workflowName: String = "Build APK",
)

object WorkflowGen {

    fun generate(f: WorkflowForm): String {
        val repoName = f.targetRepo.substringAfter('/').ifBlank { "app" }
        val debugCommand = f.buildCommand.replace("assembleRelease", "assembleDebug")
        val releaseFile = f.releaseName
            .replace("{repo}", repoName)
            .replace("{version}", "\$VERSION")
        val lines = mutableListOf<String>()
        lines += "name: ${f.workflowName}"
        lines += ""
        lines += "on:"
        lines += "  push:"
        lines += "    branches: [${f.branch}]"
        lines += "  workflow_dispatch:"
        lines += ""
        lines += "permissions:"
        lines += "  contents: write"
        lines += ""
        lines += "jobs:"
        lines += "  build:"
        lines += "    runs-on: ubuntu-latest"
        lines += "    steps:"
        lines += "      - name: Checkout"
        lines += "        uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1"
        lines += ""
        lines += "      - name: Set up JDK ${f.jdkVersion}"
        lines += "        uses: actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6.3.0"
        lines += "        with:"
        lines += "          distribution: temurin"
        lines += "          java-version: '${f.jdkVersion}'"
        lines += ""
        lines += "      - name: Set up Gradle"
        lines += "        uses: gradle/actions/setup-gradle@45ef3475982387c16ac1c8c5cf827f9529401e2f # v6.5.0"
        lines += "        with:"
        lines += "          gradle-version: '${f.gradleVersion}'"
        lines += ""
        lines += "      - name: Decode keystore (if secret set)"
        lines += "        env:"
        lines += "          KEYSTORE_BASE64: \${{ secrets.KEYSTORE_BASE64 }}"
        lines += "          KEYSTORE_SHA256: \${{ secrets.KEYSTORE_SHA256 }}"
        lines += "        run: |"
        lines += "          if [ -n \"\$KEYSTORE_BASE64\" ]; then"
        lines += "            echo \"\$KEYSTORE_BASE64\" | base64 -d > \"\$RUNNER_TEMP/release.keystore\""
        lines += "            if [ -n \"\$KEYSTORE_SHA256\" ]; then"
        lines += "              echo \"\$KEYSTORE_SHA256  \$RUNNER_TEMP/release.keystore\" | sha256sum -c - || { echo \"钥匙文件校验不符，疑似上传截断\"; exit 1; }"
        lines += "            fi"
        lines += "            echo \"KEYSTORE_PATH=\$RUNNER_TEMP/release.keystore\" >> \"\$GITHUB_ENV\""
        lines += "            echo \"HAS_KEYSTORE=true\" >> \"\$GITHUB_ENV\""
        lines += "          else"
        lines += "            echo \"HAS_KEYSTORE=false\" >> \"\$GITHUB_ENV\""
        lines += "          fi"
        lines += ""
        lines += "      - name: Build release APK (signed)"
        lines += "        if: env.HAS_KEYSTORE == 'true'"
        lines += "        env:"
        lines += "          KEYSTORE_PASSWORD: \${{ secrets.KEYSTORE_PASSWORD }}"
        lines += "          KEY_ALIAS: \${{ secrets.KEY_ALIAS }}"
        lines += "          KEY_PASSWORD: \${{ secrets.KEY_PASSWORD }}"
        lines += "        run: ${f.buildCommand}"
        lines += ""
        lines += "      - name: Build debug APK (no keystore secret)"
        lines += "        if: env.HAS_KEYSTORE != 'true'"
        lines += "        run: $debugCommand"
        lines += ""
        lines += "      - name: Upload APK"
        lines += "        uses: actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7.0.2"
        lines += "        with:"
        lines += "          name: $repoName-apk"
        lines += "          path: ${f.apkDir}/**/*.apk"
        lines += "          if-no-files-found: error"
        if (f.publishRelease) {
            lines += ""
            lines += "      - name: Publish APK to GitHub Release"
            lines += "        env:"
            lines += "          GH_TOKEN: \${{ github.token }}"
            lines += "        run: |"
            lines += "          GRADLE_FILE=${f.moduleDir}/build.gradle"
            lines += "          [ -f \"\$GRADLE_FILE\" ] || GRADLE_FILE=${f.moduleDir}/build.gradle.kts"
            lines += "          VERSION=\$(grep -o 'versionName[ =]*\"[^\"]*\"' \"\$GRADLE_FILE\" | head -1 | cut -d'\"' -f2)"
            lines += "          TAG=\"v\$VERSION\""
            lines += "          APK=\$(find ${f.apkDir} -name '*.apk' | head -1)"
            lines += "          cp \"\$APK\" \"$releaseFile\""
            lines += "          sha256sum \"$releaseFile\" > SHA256SUMS.txt"
            lines += "          if gh release view \"\$TAG\" >/dev/null 2>&1; then"
            lines += "            gh release upload \"\$TAG\" \"$releaseFile\" SHA256SUMS.txt --clobber"
            lines += "          else"
            lines += "            gh release create \"\$TAG\" \"$releaseFile\" SHA256SUMS.txt --title \"$repoName \$TAG\" --notes \"自动构建发布 \$TAG\" --target \"\$GITHUB_SHA\""
            lines += "          fi"
        }
        return lines.joinToString("\n") + "\n"
    }

    /** 表单校验，返回错误列表（空=通过）。 */
    fun validateForm(f: WorkflowForm): List<String> {
        val errors = mutableListOf<String>()
        val repoParts = f.targetRepo.trim().split('/')
        if (repoParts.size != 2 || repoParts.any { it.isBlank() || it.any { c -> c.isWhitespace() } }) {
            errors += "目标仓库应为 owner/repo"
        }
        fun field(name: String, value: String, pattern: Regex? = null) {
            if (value.isBlank()) errors += "$name 不能为空"
            else if (value.any { it == '\n' || it == '\r' || it.code < 0x20 }) {
                errors += "$name 不能含换行或控制字符"
            } else if (pattern != null && !pattern.matches(value.trim())) {
                errors += "$name 格式不对：$value"
            }
        }
        field("触发分支", f.branch, Regex("[A-Za-z0-9._/-]+"))
        field("JDK 版本", f.jdkVersion, Regex("[0-9]+"))
        field("Gradle 版本", f.gradleVersion, Regex("[0-9]+(\\.[0-9]+)*"))
        field("构建命令", f.buildCommand)
        field("模块目录", f.moduleDir, Regex("[A-Za-z0-9._/-]+"))
        field("APK 输出目录", f.apkDir, Regex("[A-Za-z0-9._/*-]+"))
        field("发布包命名", f.releaseName, Regex("[A-Za-z0-9._{}-]+"))
        field("工作流名称", f.workflowName)
        if (f.moduleDir.startsWith("/") || f.moduleDir.split('/').contains("..")) {
            errors += "模块目录须为仓库内相对路径"
        }
        if (f.apkDir.startsWith("/") || f.apkDir.split('/').contains("..")) {
            errors += "APK 输出目录须为仓库内相对路径"
        }
        return errors
    }

    /** 保存前校验（手动微调后也走这道）：YAML 基本格式 + Secrets 名与签名档案一致。 */
    fun validateYaml(yaml: String): List<String> {
        val errors = mutableListOf<String>()
        if (yaml.isBlank()) return listOf("工作流内容为空")
        if (yaml.contains('\t')) errors += "YAML 不能用 Tab 缩进"
        for (key in listOf("name:", "on:", "jobs:", "steps:")) {
            if (!yaml.lines().any { it.trimStart().startsWith(key) }) {
                errors += "缺少 $key 段"
            }
        }
        for (name in SigningSecrets.NAMES) {
            if (!yaml.contains("secrets.$name")) {
                errors += "缺少签名变量 secrets.$name，与签名档案推送的五项不一致"
            }
        }
        if (!yaml.contains(".github") && !yaml.contains("actions/checkout@")) {
            errors += "缺少 checkout 步骤"
        }
        return errors
    }
}
