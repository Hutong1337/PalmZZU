package com.palmzzu.app.domain.pickup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 地址本纯规则：校验、默认地址唯一置顶、增删改与复制格式。 */
class PickupAddressRulesTest {

    private fun address(
        id: String,
        label: String = "家",
        name: String = "张三",
        phone: String = "13800000000",
        detail: String = "柳园20号楼101",
        isDefault: Boolean = false,
        updatedAt: Long = 100L,
    ) = Address(id, label, name, phone, detail, isDefault, updatedAt)

    @Test
    fun `必填与手机号 11 位校验`() {
        val empty = PickupAddressRules.validate("", "", "")
        assertFalse(empty.ok)
        assertNotNull(empty.nameError)
        assertNotNull(empty.phoneError)
        assertNotNull(empty.detailError)

        assertNotNull(PickupAddressRules.validate("张三", "1380000000", "x").phoneError) // 10 位
        assertNotNull(PickupAddressRules.validate("张三", "138000000000", "x").phoneError) // 12 位
        assertNotNull(PickupAddressRules.validate("张三", "1380000000a", "x").phoneError) // 非数字
        assertNotNull(PickupAddressRules.validate("张三", "138-0000-0000", "x").phoneError)

        assertTrue(PickupAddressRules.validate("张三", "13800000000", "柳园20号楼101", "家").ok)
        assertNotNull(PickupAddressRules.validate("张三", "13800000000", "x", "这个标签实在是太长了啊").labelError)
    }

    @Test
    fun `新增第一条自动默认 标签留空用其他`() {
        val list = PickupAddressRules.upsert(
            emptyList(),
            AddressDraft(label = "", name = " 张三 ", phone = "13800000000", detail = " 柳园20号楼101 "),
            now = 1000L,
        )
        assertEquals(1, list.size)
        val a = list.single()
        assertTrue(a.isDefault)
        assertEquals("其他", a.label)
        assertEquals("张三", a.name)
        assertEquals("柳园20号楼101", a.detail)
        assertEquals("addr:1000", a.id)
        assertEquals(1000L, a.updatedAt)
    }

    @Test
    fun `设默认唯一 且默认置顶`() {
        val base = listOf(
            address(id = "a", isDefault = true, updatedAt = 100L),
            address(id = "b", updatedAt = 200L),
        )
        val updated = PickupAddressRules.upsert(
            base,
            AddressDraft(id = null, label = "学校", name = "李四", phone = "13900000000", detail = "荷园1号楼", isDefault = true),
            now = 300L,
        )
        assertEquals(listOf("addr:300", "b", "a"), updated.map { it.id })
        assertEquals(1, updated.count { it.isDefault })
        assertEquals("addr:300", updated.first { it.isDefault }.id)
        assertFalse(updated.first { it.id == "a" }.isDefault)
    }

    @Test
    fun `编辑保留 id 并更新时间 不丢默认`() {
        val base = listOf(address(id = "a", isDefault = true, updatedAt = 100L))
        val edited = PickupAddressRules.upsert(
            base,
            AddressDraft(id = "a", label = "学校", name = "张三", phone = "13800000001", detail = "新地址", isDefault = false),
            now = 500L,
        )
        val a = edited.single()
        assertEquals("a", a.id)
        assertEquals("新地址", a.detail)
        assertEquals("13800000001", a.phone)
        assertEquals(500L, a.updatedAt)
        assertTrue("编辑后仍要有一个默认地址", a.isDefault)
    }

    @Test
    fun `setDefault 唯一并置顶`() {
        val base = listOf(
            address(id = "a", isDefault = true, updatedAt = 100L),
            address(id = "b", updatedAt = 200L),
        )
        val updated = PickupAddressRules.setDefault(base, "b")
        assertEquals(listOf("b", "a"), updated.map { it.id })
        assertEquals(1, updated.count { it.isDefault })
        assertEquals("b", updated.first().id)
        // 不存在的 id 原样返回
        assertEquals(base, PickupAddressRules.setDefault(base, "zzz"))
    }

    @Test
    fun `删除默认地址后把最近更新的顶上来 删除最后一条得到空`() {
        val base = listOf(
            address(id = "a", isDefault = true, updatedAt = 100L),
            address(id = "b", updatedAt = 200L),
            address(id = "c", updatedAt = 150L),
        )
        val afterDelete = PickupAddressRules.delete(base, "a")
        assertEquals(listOf("b", "c"), afterDelete.map { it.id })
        assertEquals("b", afterDelete.first { it.isDefault }.id)
        assertEquals(1, afterDelete.count { it.isDefault })

        val onlyOne = PickupAddressRules.delete(listOf(address(id = "a", isDefault = true)), "a")
        assertTrue(onlyOne.isEmpty())
    }

    @Test
    fun `删除非默认地址不影响默认`() {
        val base = listOf(
            address(id = "a", isDefault = true, updatedAt = 100L),
            address(id = "b", updatedAt = 200L),
        )
        val after = PickupAddressRules.delete(base, "b")
        assertEquals(listOf("a"), after.map { it.id })
        assertTrue(after.single().isDefault)
    }

    @Test
    fun `复制整段格式 姓名 电话 地址`() {
        val a = address(id = "a", name = "张三", phone = "13800000000", detail = "柳园20号楼101")
        assertEquals("张三 13800000000 柳园20号楼101", PickupAddressRules.copyText(a))
    }

    @Test
    fun `normalizeDefaults 没有默认时取最近更新`() {
        val list = listOf(
            address(id = "a", updatedAt = 100L),
            address(id = "b", updatedAt = 200L),
        )
        val normalized = PickupAddressRules.normalizeDefaults(list)
        assertEquals("b", normalized.single { it.isDefault }.id)
        assertNull(normalized.firstOrNull { it.id == "a" && it.isDefault })
    }
}
