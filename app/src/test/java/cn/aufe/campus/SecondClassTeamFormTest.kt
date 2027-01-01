package cn.aufe.campus

import cn.aufe.campus.data.model.SecondClassOption
import cn.aufe.campus.data.model.SecondClassTeamDraft
import cn.aufe.campus.data.model.SecondClassTeamField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 注册团队 / 加入组织的模型层单测（v1.20.0）。
 *
 * 这几条规则都是踩出来的：
 * 1. `Regular` 是逗号分隔的选项串，可能是全角逗号、可能带空格；
 * 2. 学院的下拉要用 `Code` 提交，不是 `ID`，用错会「学院不存在」；
 * 3. `DoUpdate`/`DoDelete` 只对 State=1 的草稿开放，界面必须先判 editable。
 */
class SecondClassTeamFormTest {

    @Test
    fun `单选字段的选项按逗号拆开并去掉空项`() {
        val f = SecondClassTeamField(name = "社会渠道", fieldType = 9, regular = "有,无")
        assertEquals(listOf("有", "无"), f.options)

        // 平台后台编辑过的选项常带空格、全角逗号，甚至末尾多一个逗号
        val messy = SecondClassTeamField(regular = " 有 ，无 ,, ")
        assertEquals(listOf("有", "无"), messy.options)

        // 没有 Regular 就是普通输入框，不能渲染成空的一排胶囊
        assertTrue(SecondClassTeamField(regular = "").options.isEmpty())
    }

    @Test
    fun `字段类型决定输入方式`() {
        assertTrue(SecondClassTeamField(fieldType = 2).multiline)
        assertFalse(SecondClassTeamField(fieldType = 2).numeric)

        assertTrue(SecondClassTeamField(fieldType = 3).numeric)
        assertTrue(SecondClassTeamField(fieldType = 4).numeric)
        assertFalse(SecondClassTeamField(fieldType = 4).multiline)

        // 9 是单选，不走文本框
        assertFalse(SecondClassTeamField(fieldType = 9).multiline)
    }

    @Test
    fun `学院选项提交的是 Code 而不是 ID`() {
        val depart = SecondClassOption(id = "3baa8f3f", code = "10378320", name = "计算机与信息工程学院")
        assertEquals("10378320", depart.key)

        // 省份/城市/主题没有 Code，退回 ID
        val city = SecondClassOption(id = "341800", name = "宣城市")
        assertEquals("341800", city.key)
    }

    @Test
    fun `只有待提交的申报可以改和删`() {
        assertTrue(SecondClassTeamDraft(state = 1).editable)
        assertTrue("平台有时只给中文状态名", SecondClassTeamDraft(state = 0, stateName = "待提交").editable)

        assertFalse(SecondClassTeamDraft(state = 2).editable)
        assertFalse(SecondClassTeamDraft(state = 3, stateName = "学院已通过").editable)
    }

    @Test
    fun `申报状态文案兜底`() {
        assertEquals("待提交", SecondClassTeamDraft(state = 1).statusText)
        assertEquals("已提交", SecondClassTeamDraft(state = 2).statusText)
        // 平台给了名字就照用
        assertEquals("已立项", SecondClassTeamDraft(state = 5, stateName = "已立项").statusText)
    }
}
