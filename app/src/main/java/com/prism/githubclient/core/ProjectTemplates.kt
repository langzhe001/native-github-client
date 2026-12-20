package com.prism.githubclient.core

/**
 * 语言项目模板（v0.31.0）：一键建仓套模板开编。
 * 模板含入口文件、README 与云端运行 workflow，编译交 Actions。
 */
object ProjectTemplates {

    data class Template(
        val id: String,
        val title: String,
        val language: String,
        val files: Map<String, String>,
    )

    private fun withWorkflow(
        language: String, entry: String, files: Map<String, String>,
    ): Map<String, String> {
        val plan = CloudRun.planForFile(entry)
            ?: CloudRun.detect(files.keys.toList())
        return if (plan == null) files
        else files + (CloudRun.WORKFLOW_PATH to CloudRun.workflowYaml(plan))
    }

    val all: List<Template> = listOf(
        Template("node", "Node.js 服务", "javascript", withWorkflow(
            "javascript", "index.js", mapOf(
                "index.js" to "const http = require('http');\n" +
                    "const server = http.createServer((req, res) => {\n" +
                    "  res.end('hello from node');\n});\n" +
                    "server.listen(3000, () => console.log('listening 3000'));\n",
                "package.json" to "{\n  \"name\": \"app\",\n  \"version\": \"1.0.0\",\n" +
                    "  \"main\": \"index.js\",\n  \"scripts\": { \"start\": \"node index.js\" }\n}\n",
                "README.md" to "# Node.js 项目\n\n编辑器改代码，点「云端运行」在 Actions 运行。\n",
            ))),
        Template("python", "Python 脚本", "python", withWorkflow(
            "python", "main.py", mapOf(
                "main.py" to "def main():\n    print('hello from python')\n\n\n" +
                    "if __name__ == '__main__':\n    main()\n",
                "requirements.txt" to "",
                "README.md" to "# Python 项目\n\n编辑器改代码，点「云端运行」在 Actions 运行。\n",
            ))),
        Template("kotlin", "Kotlin 程序", "kotlin", withWorkflow(
            "kotlin", "Main.kt", mapOf(
                "Main.kt" to "fun main() {\n    println(\"hello from kotlin\")\n}\n",
                "README.md" to "# Kotlin 项目\n\n编辑器改代码，点「云端运行」在 Actions 编译运行。\n",
            ))),
        Template("java", "Java 程序", "java", withWorkflow(
            "java", "Main.java", mapOf(
                "Main.java" to "public class Main {\n" +
                    "    public static void main(String[] args) {\n" +
                    "        System.out.println(\"hello from java\");\n    }\n}\n",
                "README.md" to "# Java 项目\n\n编辑器改代码，点「云端运行」在 Actions 编译运行。\n",
            ))),
        Template("go", "Go 程序", "go", withWorkflow(
            "go", "main.go", mapOf(
                "main.go" to "package main\n\nimport \"fmt\"\n\n" +
                    "func main() {\n\tfmt.Println(\"hello from go\")\n}\n",
                "go.mod" to "module app\n\ngo 1.22\n",
                "README.md" to "# Go 项目\n\n编辑器改代码，点「云端运行」在 Actions 运行。\n",
            ))),
        Template("rust", "Rust 程序", "rust", withWorkflow(
            "rust", "main.rs", mapOf(
                "main.rs" to "fn main() {\n    println!(\"hello from rust\");\n}\n",
                "README.md" to "# Rust 项目\n\n编辑器改代码，点「云端运行」在 Actions 编译运行。\n",
            ))),
        Template("php", "PHP 脚本", "php", withWorkflow(
            "php", "index.php", mapOf(
                "index.php" to "<?php\necho \"hello from php\\n\";\n",
                "README.md" to "# PHP 项目\n\n编辑器改代码，点「云端运行」在 Actions 运行。\n",
            ))),
        Template("web", "网页 HTML/CSS/JS", "html", mapOf(
            "index.html" to "<!DOCTYPE html>\n<html lang=\"zh-CN\">\n<head>\n" +
                "<meta charset=\"utf-8\">\n<title>app</title>\n" +
                "<link rel=\"stylesheet\" href=\"style.css\">\n</head>\n<body>\n" +
                "<h1>hello</h1>\n<script src=\"app.js\"></script>\n</body>\n</html>\n",
            "style.css" to "body { font-family: sans-serif; margin: 2rem; }\n",
            "app.js" to "console.log('hello from web');\n",
            "README.md" to "# 网页项目\n\n编辑器改代码，README 预览与仓库 Pages 发布。\n",
        )),
    )

    fun byId(id: String): Template? = all.firstOrNull { it.id == id }
}
