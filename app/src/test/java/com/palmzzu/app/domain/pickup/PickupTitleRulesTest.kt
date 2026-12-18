package com.palmzzu.app.domain.pickup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 快递卡片标题关键词规则：预算内原样、超长截断、标点断句、ASCII 串不被切半。 */
class PickupTitleRulesTest {

    @Test
    fun `短标题原样返回且不可展开`() {
        assertEquals("柳园驿站", PickupTitleRules.keyword("柳园驿站"))
        assertFalse(PickupTitleRules.isExpandable("柳园驿站"))
        assertEquals("艾本耳机", PickupTitleRules.keyword("  艾本耳机  "))
    }

    @Test
    fun `超长中文标题只取预算内的关键词`() {
        val full = "小猫刺绣补丁贴自粘免缝羽绒服衣服包包修补贴高端可水洗可爱布贴"
        val kw = PickupTitleRules.keyword(full)
        assertEquals("小猫刺绣补丁贴自粘免", kw)
        assertTrue(PickupTitleRules.displayWidth(kw) <= PickupTitleRules.KEYWORD_WIDTH_BUDGET)
        assertTrue(PickupTitleRules.isExpandable(full))
    }

    @Test
    fun `数字字母串不被切成半截`() {
        // 「100W」正好跨过预算线：回退到整串之前，而不是留下「…数据线10」
        val full = "爱国者TypeC数据线100W/66W超级快充线6A华为P50Mate荣耀小米通用"
        assertEquals("爱国者TypeC数据线", PickupTitleRules.keyword(full))
    }

    @Test
    fun `中英混排按显示宽度截断`() {
        val full = "艾本 C-200A大学英语四六级考试调频耳机无线FM专用四级听力耳机"
        assertEquals("艾本 C-200A大学英语", PickupTitleRules.keyword(full))
    }

    @Test
    fun `预算内的标点优先断句`() {
        val full = "华为Mate60手机壳，超薄防摔磨砂全包保护套"
        assertEquals("华为Mate60手机壳", PickupTitleRules.keyword(full))
    }

    @Test
    fun `空白与换行归一`() {
        assertEquals("小猫 补丁贴", PickupTitleRules.normalize(" 小猫 \n\t 补丁贴 "))
        assertEquals("", PickupTitleRules.keyword("   "))
        assertFalse(PickupTitleRules.isExpandable(""))
    }

    @Test
    fun `只有英文数字的长名称也能取到非空关键词`() {
        val full = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val kw = PickupTitleRules.keyword(full)
        assertTrue(kw.isNotEmpty())
        assertTrue(full.startsWith(kw))
        assertTrue(PickupTitleRules.isExpandable(full))
    }
}