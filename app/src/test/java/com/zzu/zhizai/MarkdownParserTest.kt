package com.zzu.zhizai

import com.zzu.zhizai.ui.components.BulletItem
import com.zzu.zhizai.ui.components.InlineNode
import com.zzu.zhizai.ui.components.MarkdownBlock
import com.zzu.zhizai.ui.components.OrderedItem
import com.zzu.zhizai.ui.components.TableAlignment
import com.zzu.zhizai.ui.components.parseInlineMarkdown
import com.zzu.zhizai.ui.components.parseMarkdownBlocks
import com.zzu.zhizai.ui.components.splitTableRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `parseMarkdownBlocks handles headings paragraphs code blocks and thematic breaks`() {
        val raw = """
            # 一级标题
            ## 二级标题 ##
            ### 三级标题
            #### 四级标题
            ##### 五级标题
            ###### 六级标题

            第一行
            第二行

            ---

            ***

            ```kotlin
            fun greet() = "hi"
            ```

            ~~~
            unclosed fence line
        """.trimIndent()

        val blocks = parseMarkdownBlocks(raw)
        assertEquals(MarkdownBlock.Heading(1, "一级标题"), blocks[0])
        assertEquals(MarkdownBlock.Heading(2, "二级标题"), blocks[1])
        assertEquals(MarkdownBlock.Heading(3, "三级标题"), blocks[2])
        assertEquals(MarkdownBlock.Heading(4, "四级标题"), blocks[3])
        assertEquals(MarkdownBlock.Heading(5, "五级标题"), blocks[4])
        assertEquals(MarkdownBlock.Heading(6, "六级标题"), blocks[5])
        assertEquals(MarkdownBlock.Paragraph("第一行\n第二行"), blocks[6])
        assertEquals(MarkdownBlock.ThematicBreak, blocks[7])
        assertEquals(MarkdownBlock.ThematicBreak, blocks[8])
        assertEquals(
            MarkdownBlock.FencedCodeBlock(language = "kotlin", code = """fun greet() = "hi""""),
            blocks[9],
        )
        assertEquals(
            MarkdownBlock.FencedCodeBlock(language = null, code = "unclosed fence line"),
            blocks[10],
        )
    }

    @Test
    fun `parseMarkdownBlocks handles bullet nested task ordered lists and blockquotes`() {
        val raw = """
            - 普通项
              - 嵌套项
            - [ ] 待完成
            - [x] 已完成

            1. 第一步
            2) 第二步
              3. 子步骤

            > 外层引用
            > > 内层引用
        """.trimIndent()

        val blocks = parseMarkdownBlocks(raw)
        assertEquals(3, blocks.size)

        val bulletList = blocks[0] as MarkdownBlock.BulletList
        assertEquals(
            listOf(
                BulletItem(text = "普通项", indentLevel = 0, checked = null),
                BulletItem(text = "嵌套项", indentLevel = 1, checked = null),
                BulletItem(text = "待完成", indentLevel = 0, checked = false),
                BulletItem(text = "已完成", indentLevel = 0, checked = true),
            ),
            bulletList.items,
        )

        val orderedList = blocks[1] as MarkdownBlock.OrderedList
        assertEquals(
            listOf(
                OrderedItem(number = 1, text = "第一步", indentLevel = 0),
                OrderedItem(number = 2, text = "第二步", indentLevel = 0),
                OrderedItem(number = 3, text = "子步骤", indentLevel = 1),
            ),
            orderedList.items,
        )

        val outerQuote = blocks[2] as MarkdownBlock.BlockQuote
        assertEquals(MarkdownBlock.Paragraph("外层引用"), outerQuote.blocks[0])
        val innerQuote = outerQuote.blocks[1] as MarkdownBlock.BlockQuote
        assertEquals(MarkdownBlock.Paragraph("内层引用"), innerQuote.blocks[0])
    }

    @Test
    fun `parseMarkdownBlocks handles GFM tables with alignments escaped pipes and uneven rows`() {
        val raw = """
            说明文字
            | 节次 | 课程 | 备注 |
            | :--- | :---: | ---: |
            | 1-2 | 高数 | A\|B |
            | 3-4 | 大英 |
            | 5-6 | 体育 | 操场 | 多余列 |
        """.trimIndent()

        val blocks = parseMarkdownBlocks(raw)
        assertEquals(2, blocks.size)
        assertEquals(MarkdownBlock.Paragraph("说明文字"), blocks[0])

        val table = blocks[1] as MarkdownBlock.Table
        assertEquals(listOf("节次", "课程", "备注"), table.headers)
        assertEquals(listOf(TableAlignment.START, TableAlignment.CENTER, TableAlignment.END), table.alignments)
        assertEquals(
            listOf(
                listOf("1-2", "高数", "A|B"),
                listOf("3-4", "大英", ""),
                listOf("5-6", "体育", "操场"),
            ),
            table.rows,
        )

        assertEquals(listOf("a", "b|c", "d"), splitTableRow("""| a | b\|c | d |"""))
    }

    @Test
    fun `parseInlineMarkdown handles formatting code links escapes and word boundaries`() {
        val bold = parseInlineMarkdown("**加粗** 和 *斜体* 和 ***粗斜*** 和 ~~删除~~")
        assertEquals(
            listOf(
                InlineNode.Bold(listOf(InlineNode.Text("加粗"))),
                InlineNode.Text(" 和 "),
                InlineNode.Italic(listOf(InlineNode.Text("斜体"))),
                InlineNode.Text(" 和 "),
                InlineNode.BoldItalic(listOf(InlineNode.Text("粗斜"))),
                InlineNode.Text(" 和 "),
                InlineNode.Strikethrough(listOf(InlineNode.Text("删除"))),
            ),
            bold,
        )

        val code = parseInlineMarkdown("代码 `**not bold**` 以及 `` `tick` ``")
        assertEquals(
            listOf(
                InlineNode.Text("代码 "),
                InlineNode.Code("**not bold**"),
                InlineNode.Text(" 以及 "),
                InlineNode.Code("`tick`"),
            ),
            code,
        )

        val links = parseInlineMarkdown("访问 [**郑大官网**](https://www.zzu.edu.cn/a(b)) 或 https://example.com/path。")
        assertEquals(
            listOf(
                InlineNode.Text("访问 "),
                InlineNode.Link(
                    labelChildren = listOf(InlineNode.Bold(listOf(InlineNode.Text("郑大官网")))),
                    url = "https://www.zzu.edu.cn/a(b)",
                ),
                InlineNode.Text(" 或 "),
                InlineNode.Link(
                    labelChildren = listOf(InlineNode.Text("https://example.com/path")),
                    url = "https://example.com/path",
                ),
                InlineNode.Text("。"),
            ),
            links,
        )

        val identifiers = parseInlineMarkdown("工具 query_empty_classrooms 与 start_thinking 不应斜体")
        assertEquals(
            listOf(InlineNode.Text("工具 query_empty_classrooms 与 start_thinking 不应斜体")),
            identifiers,
        )

        val escaped = parseInlineMarkdown("""\*原样\* \_下划线\_ \`反引号\`""")
        assertEquals(
            listOf(InlineNode.Text("*原样* _下划线_ `反引号`")),
            escaped,
        )

        val unclosed = parseInlineMarkdown("**未闭合 *也不闭合 `代码")
        assertTrue(unclosed.isNotEmpty())
        assertEquals(listOf(InlineNode.Text("**未闭合 *也不闭合 `代码")), unclosed)
    }
}
