package cn.aufe.campus

import cn.aufe.campus.data.api.cleanTeacherName
import cn.aufe.campus.data.api.parseTeacherItems
import cn.aufe.campus.data.api.parseTeacherSnapshot
import cn.aufe.campus.data.api.sortTeachers
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 教师评价解析（v1.28.11，移植自网页版 teacher-eval.js）单测。
 */
class TeacherEvalTest {

    private val itemsJson = JSONArray(
        """
        [
          {
            "id": "t1", "name": "张凤莲*", "department": "会计学院",
            "ratingOverall": 9.123, "ratingTeaching": 9.0, "ratingAttendance": 8.555, "ratingGrading": 9.2,
            "ratingCount": 32,
            "tags": [
              {"name": "认真负责", "sentiment": "positive", "count": 15},
              {"name": "点名频繁", "sentiment": "negative", "count": 4},
              {"name": "", "sentiment": "positive", "count": 1}
            ],
            "courses": [{"name": "财务报表分析", "code": "18AC0100"}, {"name": "", "code": ""}]
          },
          {
            "id": "t2", "name": "张凤莲", "department": "金融学院",
            "ratingOverall": 8.0, "ratingTeaching": 8.0, "ratingAttendance": 8.0, "ratingGrading": 8.0,
            "ratingCount": 5, "tags": [], "courses": []
          },
          {
            "id": "t3", "name": "张凤莲莲", "department": "其他",
            "ratingOverall": 9.9, "ratingCount": 99, "tags": [], "courses": []
          }
        ]
        """.trimIndent()
    )

    @Test
    fun `清理教师姓名去星号与空白`() {
        assertEquals("张凤莲", cleanTeacherName("张凤莲*"))
        assertEquals("张凤莲", cleanTeacherName(" 张凤莲＊ "))
        assertEquals("李 明", cleanTeacherName("李\u3000明"))
        assertEquals("", cleanTeacherName(null))
        assertEquals("", cleanTeacherName(" ** "))
    }

    @Test
    fun `解析并按姓名精确过滤教师`() {
        val list = parseTeacherItems(itemsJson, filterName = "张凤莲")
        assertEquals(2, list.size)
        // 同名字段被清理后的「张凤莲*」也匹配，但「张凤莲莲」不匹配
        assertTrue(list.all { it.name == "张凤莲" })
        val first = list.first { it.id == "t1" }
        assertEquals("会计学院", first.department)
        assertEquals(9.12, first.ratingOverall, 0.0001)
        assertEquals(8.56, first.ratingAttendance, 0.0001)
        assertEquals(2, first.tags.size)
        assertEquals("negative", first.tags[1].sentiment)
        assertTrue(first.tags[1].isNegative)
        assertEquals(4, first.tags[1].count)
        assertEquals(1, first.courses.size)
        assertEquals("财务报表分析", first.courses[0].name)
    }

    @Test
    fun `去重并按评价条数与总分降序`() {
        val raw = parseTeacherItems(itemsJson).map {
            // 去掉末尾星号后的同名教师
            it.copy(name = cleanTeacherName(it.name))
        }
        val sorted = sortTeachers(raw)
        // t3 评价条数最多排最前；同名不同 id 都保留
        assertEquals(3, sorted.size)
        assertEquals("t3", sorted[0].id)
        assertEquals("t1", sorted[1].id)
        assertEquals("t2", sorted[2].id)
        // 相同 id 重复只保留一条
        val deduped = sortTeachers(raw + raw)
        assertEquals(3, deduped.size)
    }

    @Test
    fun `解析内置教师评价快照`() {
        val snap = parseTeacherSnapshot(
            """
            {
              "source": "复联课程备忘录",
              "fetchedAt": "2026-12-17",
              "count": 2,
              "teachers": [
                {"id": "a", "name": "王亚伟", "department": "艺术学院",
                 "ratingOverall": 9.56, "ratingCount": 32, "tags": [], "courses": []},
                {"id": "b", "name": "王亚伟", "department": "其他学院",
                 "ratingOverall": 7.1, "ratingCount": 3, "tags": [], "courses": []},
                {"id": "c", "name": "李四", "department": "管理学院",
                 "ratingOverall": 8.2, "ratingCount": 10, "tags": [], "courses": []}
              ]
            }
            """.trimIndent()
        )
        assertEquals("复联课程备忘录", snap.source)
        assertEquals("2026-12-17", snap.fetchedAt)
        assertEquals(2, snap.count)
        val wang = snap.byName["王亚伟"].orEmpty()
        assertEquals(2, wang.size)
        // 按评价条数降序
        assertEquals("艺术学院", wang[0].department)
        assertEquals(1, snap.byName["李四"].orEmpty().size)
        assertTrue(snap.byName["不存在"].isNullOrEmpty())
    }
}
