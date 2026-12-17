CSV Grid
========

在 IntelliJ IDEA 里打开 CSV，在原始文本与表格之间切换。两个视图共用一份文档，确认单元格编辑后即可在文本中看到变化，保存、撤销和重做由 IDEA 处理。

.. image:: docs/images/light.png
   :alt: CSV Grid 浅色主题下的图书目录

`深色界面 <docs/images/dark.png>`_  |  `示例文件 <examples/catalog.csv>`_  |  `MIT 许可证 <LICENSE>`_

安装和试用
----------

插件面向 IntelliJ IDEA 2025.2 起的版本，已在 2025.2 和 2026.3 上验证。当前界面语言为中文。

1. 准备插件 ZIP。如从源码开始，请先按下文构建。
2. 进入 **Settings → Plugins**，点击齿轮菜单中的 **Install Plugin from Disk…**，选择 ZIP，无需解压。
3. 打开 ``examples/catalog.csv``，默认进入 **CSV 表格** 页签。需要查看原文时可切换到文本页签。
4. 点击“馆藏数量”列名试用数字排序。在“备注”列筛选“星图”，双击最后一条记录可编辑跨行内容。

编辑和写回
----------

- **单元格**  双击或按 Enter 开始编辑。Shift + Enter 插入换行，Enter 确认，Esc 取消。开启“多行”可预览最多三行。
- **表头**  多条记录默认将首行用作表头。关闭“表头”即可编辑首行，或查看没有列名的文件。
- **筛选**  可搜索全部列或指定列，忽略大小写。行号对应筛选前的数据记录序号，跨行单元格仍算一条记录。
- **排序**  点击列名依次切换升序、降序和原序。排序只改变视图。清空筛选后点击“写入排序”即可重排文档。
- **行列移动**  选中单元格，上下箭头移动整行，左右箭头移动整列。移动会修改文档，移动行前需清空筛选并恢复原序。

支持逗号分隔的 ``.csv`` 文件，包括双引号转义、引号内的逗号和换行。最多支持 16,384 列。如果 IDEA 仅加载了文件预览，表格编辑会停用。遇到未闭合的引号，可在文本视图修复。

从源码构建
----------

推荐使用 JDK 25。插件编译目标为 Java 21，编译器还需能读取所选 IDEA SDK 的类文件。仓库内含 Gradle Wrapper，首次运行会下载 Gradle 9.2.1。Windows 使用 ``gradlew.bat``。

运行测试和基准只需 JDK，无需安装 IDEA。

.. code-block:: shell

   ./gradlew test
   ./gradlew benchmark

打包插件时，将 ``IDEA_HOME`` 指向本地 IntelliJ IDEA 安装目录，目录下应有 ``lib/``。macOS 使用应用包内的 ``Contents`` 目录。也可用 ``-PideaHome`` 参数指定路径。

.. code-block:: shell

   export IDEA_HOME="/Applications/IntelliJ IDEA.app/Contents"
   ./gradlew build

安装包位于 ``build/distributions/csv-grid-<version>.zip``。如只需打包，可运行 ``./gradlew buildPlugin``。

项目结构
--------

.. code-block:: text

   src/main/        CSV 解析、查询和 Swing 表格
   src/idea/        IDEA 编辑器接入和 META-INF/plugin.xml
   src/test/        解析、随机编辑与视图同步测试
   src/benchmark/   20 万行数据的查询、绘制和编辑基准
   examples/        可直接打开的公开示例
   docs/images/     使用示例文件渲染的界面截图
   gradle/wrapper/  固定版本的构建工具

贡献
----

提交修改前请运行 ``./gradlew test``。修改 IDEA 接入时，请构建并安装插件，验证文本同步、保存、撤销和重做。涉及性能的变更可附上同一环境下的基准对比。无窗口基准只覆盖表格组件，不包含 IDEA 索引和磁盘写入。

报告问题时请提供 IDEA 构建号、操作系统、复现步骤及脱敏后的最小 CSV 示例。请保留触发问题所需的引号、空字段和换行。

许可
----

CSV Grid 采用 `MIT 许可证`_。Gradle Wrapper 保留其原有的 Apache-2.0 许可声明。
