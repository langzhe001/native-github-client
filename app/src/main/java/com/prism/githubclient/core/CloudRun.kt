package com.prism.githubclient.core

/**
 * Actions 云端运行/构建（v0.30.0）：不下载语言包，编译运行交 GitHub Actions。
 * 按项目语言生成 workflow（workflow_dispatch 可手动触发），
 * 编辑器一键提交 workflow 并触发，日志/产物走已有 Actions 与下载中心。
 */
object CloudRun {

    const val WORKFLOW_PATH = ".github/workflows/cloud-run.yml"
    const val WORKFLOW_NAME = "Cloud Run"

    data class Plan(
        val language: String,
        val entry: String,
        val command: String,
        val setup: List<String>,
    )

    /** 从仓库文件清单推断语言与入口；推断不出返回 null。 */
    fun detect(files: List<String>): Plan? {
        val names = files.map { it.substringAfterLast('/') }
        fun has(name: String) = name in names
        fun first(vararg candidates: String) =
            candidates.firstOrNull { it in names }
        return when {
            has("build.gradle") || has("build.gradle.kts") ||
                files.any { it.endsWith("AndroidManifest.xml") } ->
                Plan("android", "app", "./gradlew assembleDebug || gradle assembleDebug",
                    listOf("actions/setup-java@v4 with java-version 17"))
            has("package.json") || first("index.js", "main.js", "app.js") != null ->
                Plan("javascript", first("index.js", "main.js", "app.js") ?: "index.js",
                    if (has("package.json")) "npm install --ignore-scripts && npm start || node index.js"
                    else "node ${first("index.js", "main.js", "app.js")}",
                    listOf("actions/setup-node@v4 with node-version 20"))
            has("requirements.txt") || first("main.py", "app.py") != null ->
                Plan("python", first("main.py", "app.py") ?: "main.py",
                    (if (has("requirements.txt")) "pip install -r requirements.txt && " else "") +
                        "python ${first("main.py", "app.py") ?: "main.py"}",
                    listOf("actions/setup-python@v5 with python-version '3.12'"))
            has("go.mod") || has("main.go") ->
                Plan("go", "main.go", "go run .",
                    listOf("actions/setup-go@v5 with go-version '1.22'"))
            has("Cargo.toml") || has("main.rs") ->
                Plan("rust", "src/main.rs", "cargo run --release",
                    listOf("dtolnay/rust-toolchain@stable"))
            has("composer.json") || first("index.php", "main.php") != null ->
                Plan("php", first("index.php", "main.php") ?: "index.php",
                    "php ${first("index.php", "main.php") ?: "index.php"}",
                    listOf("shivammathur/setup-php@v2 with php-version '8.3'"))
            files.any { it.endsWith(".kt") } ->
                Plan("kotlin", files.first { it.endsWith(".kt") },
                    "kotlinc *.kt -include-runtime -d app.jar && java -jar app.jar",
                    listOf("actions/setup-java@v4 with java-version 17"))
            files.any { it.endsWith(".java") } ->
                Plan("java", files.first { it.endsWith(".java") },
                    "javac *.java && java Main",
                    listOf("actions/setup-java@v4 with java-version 17"))
            else -> null
        }
    }

    /** 文件名进 shell 命令前引用：非常规名（空格/分号/$() 等）单引号包裹防注入。 */
    private fun shellArg(name: String): String =
        if (Regex("[A-Za-z0-9._/-]+").matches(name)) name
        else "'" + name.replace("'", "'\\''") + "'"

    /** 单文件语言 -> 默认运行计划（编辑器当前文件一键云端运行）。 */
    fun planForFile(path: String): Plan? {
        val rawName = path.substringAfterLast('/')
        val name = shellArg(rawName)
        return when (CodeView.languageOf(path)) {
            "javascript", "typescript" -> Plan("javascript", rawName, "node $name",
                listOf("actions/setup-node@v4 with node-version 20"))
            "python" -> Plan("python", rawName, "python $name",
                listOf("actions/setup-python@v5 with python-version '3.12'"))
            "go" -> Plan("go", rawName, "go run $name",
                listOf("actions/setup-go@v5 with go-version '1.22'"))
            "rust" -> Plan("rust", rawName,
                "rustc -O $name -o app && ./app",
                listOf("dtolnay/rust-toolchain@stable"))
            "php" -> Plan("php", rawName, "php $name",
                listOf("shivammathur/setup-php@v2 with php-version '8.3'"))
            "kotlin" -> Plan("kotlin", rawName,
                "kotlinc $name -include-runtime -d app.jar && java -jar app.jar",
                listOf("actions/setup-java@v4 with java-version 17"))
            "java" -> Plan("java", rawName,
                "javac $name && java ${shellArg(rawName.removeSuffix(".java"))}",
                listOf("actions/setup-java@v4 with java-version 17"))
            "shell" -> Plan("shell", rawName, "bash $name", emptyList())
            else -> null
        }
    }

    /** 生成 workflow YAML；命令可表单修改后传入覆盖。 */
    fun workflowYaml(plan: Plan, commandOverride: String = ""): String {
        val command = commandOverride.ifBlank { plan.command }
        val sb = StringBuilder()
        sb.appendLine("name: $WORKFLOW_NAME")
        sb.appendLine("on:")
        sb.appendLine("  workflow_dispatch:")
        sb.appendLine("permissions:")
        sb.appendLine("  contents: read")
        sb.appendLine("jobs:")
        sb.appendLine("  run:")
        sb.appendLine("    runs-on: ubuntu-latest")
        sb.appendLine("    timeout-minutes: 15")
        sb.appendLine("    steps:")
        sb.appendLine("      - uses: actions/checkout@v4")
        for (setup in plan.setup) {
            val (action, with) = setup.split(" with ", limit = 2)
                .let { it[0] to it.getOrNull(1) }
            sb.appendLine("      - uses: $action")
            if (with != null) {
                sb.appendLine("        with:")
                val (k, v) = with.split(" ", limit = 2)
                sb.appendLine("          $k: $v")
            }
        }
        if (plan.language == "kotlin") {
            sb.appendLine("      - name: Install Kotlin compiler")
            sb.appendLine("        run: |")
            sb.appendLine("          curl -fsSL -o /tmp/kotlin.zip https://github.com/JetBrains/kotlin/releases/download/v2.0.20/kotlin-compiler-2.0.20.zip")
            sb.appendLine("          unzip -q /tmp/kotlin.zip -d /tmp")
            sb.appendLine("          echo \"/tmp/kotlinc/bin\" >> \$GITHUB_PATH")
        }
        sb.appendLine("      - name: Run (${FormatLogic.displayName(plan.language)})")
        sb.appendLine("        run: $command")
        if (plan.language == "android") {
            sb.appendLine("      - name: Upload APK")
            sb.appendLine("        uses: actions/upload-artifact@v4")
            sb.appendLine("        with:")
            sb.appendLine("          name: apk")
            sb.appendLine("          path: '**/*.apk'")
        }
        return sb.toString()
    }

    /** 校验生成结果含触发与运行步（防模板改坏）。 */
    fun validate(yaml: String): List<String> {
        val problems = mutableListOf<String>()
        if (!yaml.contains("workflow_dispatch")) problems += "缺少 workflow_dispatch 触发"
        if (!yaml.contains("runs-on:")) problems += "缺少 runs-on"
        if (!yaml.contains("actions/checkout")) problems += "缺少 checkout 步"
        if (yaml.contains('\t')) problems += "YAML 含制表符"
        return problems
    }
}
