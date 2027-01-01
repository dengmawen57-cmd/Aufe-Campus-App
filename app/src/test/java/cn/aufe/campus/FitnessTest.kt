package cn.aufe.campus

import cn.aufe.campus.data.api.FitnessStandard
import cn.aufe.campus.data.model.FitnessKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 体测计算（v1.27.3）。
 *
 * 直接读真实的 assets/fitness_standard.json —— 评分表是手工导出的，
 * 任何一行错位都会让全校用户算错分，用真数据跑才放心。
 */
class FitnessTest {

    private val data = FitnessStandard.parse(
        File("src/main/assets/fitness_standard.json").readText()
    )

    @Test
    fun universityHasSevenItemsAndFullWeight() {
        val items = data.items("大一", "男")
        assertEquals(7, items.size)
        assertEquals(100, items.sumOf { it.weight })
        assertTrue(items.any { it.key == "耐力" })
        assertTrue(items.any { it.key == "立定跳远" })
        // BMI 之外的六项都要能查到表
        items.filter { it.kind != FitnessKind.BMI }
            .forEach { assertTrue("缺表：${it.table}/${it.col}", data.rows(it.table, it.col).isNotEmpty()) }
    }

    @Test
    fun gradeColumnMapping() {
        // 大一/大二 共用一列，大三/大四 共用另一列，且数值不同
        val a = data.items("大一", "男").first { it.key == "肺活量" }
        val b = data.items("大二", "男").first { it.key == "肺活量" }
        val c = data.items("大三", "男").first { it.key == "肺活量" }
        assertEquals("大一大二", a.col)
        assertEquals("大一大二", b.col)
        assertEquals("大三大四", c.col)
        assertTrue(data.rows(c.table, c.col) != data.rows(a.table, a.col))
    }

    @Test
    fun higherIsBetterLookup() {
        val lung = data.items("大一", "男").first { it.key == "肺活量" }
        assertEquals(100, data.lookup(lung, 5040.0)?.score)
        assertEquals(100, data.lookup(lung, 6000.0)?.score)  // 超过满分档还是 100
        assertEquals(60, data.lookup(lung, 3100.0)?.score)   // 恰好压在及格线
        assertEquals(10, data.lookup(lung, 2300.0)?.score)   // 最低档
        assertEquals(null, data.lookup(lung, 2200.0))        // 低于最低档 → 0 分
    }

    @Test
    fun lowerIsBetterLookup() {
        val run50 = data.items("大一", "男").first { it.key == "50米跑" }
        assertEquals(100, data.lookup(run50, 6.7)?.score)
        assertEquals(100, data.lookup(run50, 6.0)?.score)
        assertEquals(60, data.lookup(run50, 9.1)?.score)
        assertEquals(null, data.lookup(run50, 10.5))
    }

    @Test
    fun timeInputAcceptsThreeFormats() {
        assertEquals(207.0, FitnessStandard.parseTime("3'27\"")!!, 0.001)
        assertEquals(207.0, FitnessStandard.parseTime("3:27")!!, 0.001)
        assertEquals(207.0, FitnessStandard.parseTime("3分27秒")!!, 0.001)
        assertEquals(207.0, FitnessStandard.parseTime("207")!!, 0.001)
        assertEquals(null, FitnessStandard.parseTime("abc"))
        assertEquals("3'27\"", FitnessStandard.fmtTime(207.0))
    }

    @Test
    fun bmiBands() {
        // 170cm / 60kg → 20.8，正常
        assertEquals(100, data.bmiScore("男", "大一", 170.0, 60.0)?.score)
        // 170cm / 50kg → 17.3，低体重
        assertEquals(80, data.bmiScore("男", "大一", 170.0, 50.0)?.score)
        // 170cm / 75kg → 26.0，超重
        assertEquals(80, data.bmiScore("男", "大一", 170.0, 75.0)?.score)
        // 170cm / 85kg → 29.4，肥胖
        assertEquals(60, data.bmiScore("男", "大一", 170.0, 85.0)?.score)
        assertEquals(null, data.bmiScore("男", "大一", 0.0, 60.0))
    }

    @Test
    fun fullMarksExampleScoresHundred() {
        // 每项都按 100 分档填，总分应当就是 100.0
        val raw = mutableMapOf<String, String>()
        val range = data.bmiRange("男", "大一")!!
        val mid = (range.normalMin + range.normalMax) / 2
        raw["height"] = "170"
        raw["weight"] = String.format(java.util.Locale.US, "%.1f", mid * 1.7 * 1.7)
        data.items("大一", "男").forEach { d ->
            if (d.kind == FitnessKind.BMI) return@forEach
            val top = data.rows(d.table, d.col).first()
            raw[d.key] = if (d.kind == FitnessKind.TIME)
                FitnessStandard.fmtTime(top.threshold) else FitnessStandard.fmtNum(top.threshold)
        }

        val r = FitnessStandard.compute(data, "大一", "男", raw)
        assertEquals(100.0, r.total, 0.001)
        assertEquals("优秀", r.level)
        assertEquals(0, r.missingCount)
    }

    @Test
    fun emptyInputCountsAsZero() {
        val r = FitnessStandard.compute(data, "大三", "女", emptyMap())
        assertEquals(0.0, r.total, 0.001)
        assertEquals("不及格", r.level)
        assertEquals(7, r.missingCount)
        assertEquals(100, r.weightSum)
    }

    @Test
    fun femaleUsesHerOwnTable() {
        // 女生 800 米 100 分档应该比男生 1000 米慢（阈值更大）
        val male = data.items("大一", "男").first { it.key == "耐力" }
        val female = data.items("大一", "女").first { it.key == "耐力" }
        val mTop = data.rows(male.table, male.col).first().threshold
        val fTop = data.rows(female.table, female.col).first().threshold
        assertTrue(fTop > mTop)
        assertTrue(female.label.contains("800"))
        assertTrue(male.label.contains("1000"))
    }
}
