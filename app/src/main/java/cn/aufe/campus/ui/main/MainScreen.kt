package cn.aufe.campus.ui.main

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import cn.aufe.campus.ui.CampusViewModel
import cn.aufe.campus.ui.FeatureViewModel
import cn.aufe.campus.ui.components.NavItem
import cn.aufe.campus.ui.components.PillNavBar
import cn.aufe.campus.ui.profile.ProfileScreen
import cn.aufe.campus.ui.schedule.ScheduleScreen
import cn.aufe.campus.ui.score.ScoreScreen
import cn.aufe.campus.ui.select.CourseSelectScreen

private val TABS = listOf(
    NavItem("课表", Icons.Filled.CalendarMonth, Icons.Rounded.CalendarMonth),
    NavItem("选课", Icons.AutoMirrored.Filled.PlaylistAdd, Icons.AutoMirrored.Rounded.PlaylistAdd),
    NavItem("成绩", Icons.Filled.EmojiEvents, Icons.Rounded.EmojiEvents),
    NavItem("我的", Icons.Filled.Person, Icons.Rounded.Person)
)

/**
 * 主壳层（v1.15.0 改版）。
 *
 * 底部导航从「通到底边的色块」换成**浮动胶囊**：
 * - 胶囊不贴边，左右各留 24dp，页面底色能从下面透出来，整屏不再被切成两段；
 * - 选中项是一颗实心药丸（图标 + 文字），未选中只有图标，宽度带动画；
 * - 内容区底部留 92dp，最后一屏滚到底时不会被胶囊压住。
 */
@Composable
fun MainScreen(
    vm: CampusViewModel,
    fvm: FeatureViewModel,
    onOpenPlan: () -> Unit,
    onOpenScoreQuery: () -> Unit,
    onOpenGpa: () -> Unit = {},
    onOpenYkt: () -> Unit,
    onOpenElectric: () -> Unit,
    onOpenExam: () -> Unit,
    onOpenRepair: () -> Unit,
    onOpenCompetitionHub: () -> Unit = {},
    onOpenSmartCampus: () -> Unit = {},
    onOpenExpress: () -> Unit = {},
    onOpenUJing: () -> Unit = {},
    onOpenChaoxing: () -> Unit = {},
    onOpenZhixin: () -> Unit = {},
    onOpenChxScheduleAuth: () -> Unit = {},
    onOpenSecondClass: () -> Unit = {},
    onOpenWarehouse: () -> Unit = {},
    onOpenCurriculum: () -> Unit = {},
    onOpenFitness: () -> Unit = {},
    onOpenOneStop: () -> Unit = {},
    onOpenEvaluation: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    // 横屏高度有限（尤其分屏时），压缩底栏与内容底部留白，把高度还给列表
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val contentBottom = if (landscape) 68.dp else 92.dp

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(bottom = contentBottom)
        ) {
            when (tab) {
                0 -> ScheduleScreen(
                    vm = vm,
                    onOpenYkt = onOpenYkt,
                    onOpenChaoxing = onOpenChaoxing,
                    onOpenChxScheduleAuth = onOpenChxScheduleAuth,
                    onOpenCurriculumQuery = onOpenCurriculum
                )
                1 -> CourseSelectScreen(vm = vm, fvm = fvm)
                2 -> ScoreScreen(vm = vm)
                else -> ProfileScreen(
                    vm = vm,
                    onOpenPlan = onOpenPlan,
                    onOpenScoreQuery = onOpenScoreQuery,
                    onOpenGpa = onOpenGpa,
                    onOpenYkt = onOpenYkt,
                    onOpenElectric = onOpenElectric,
                    onOpenExam = onOpenExam,
                    onOpenRepair = onOpenRepair,
                    onOpenCompetitionHub = onOpenCompetitionHub,
                    onOpenSmartCampus = onOpenSmartCampus,
                    onOpenExpress = onOpenExpress,
                    onOpenUJing = onOpenUJing,
                    onOpenChaoxing = onOpenChaoxing,
                    onOpenZhixin = onOpenZhixin,
                    onOpenSecondClass = onOpenSecondClass,
                    onOpenWarehouse = onOpenWarehouse,
                    onOpenCurriculum = onOpenCurriculum,
                    onOpenFitness = onOpenFitness,
                    onOpenOneStop = onOpenOneStop,
                    onOpenEvaluation = onOpenEvaluation,
                    onOpenSettings = onOpenSettings
                )
            }
        }

        PillNavBar(
            items = TABS,
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    horizontal = if (landscape) 150.dp else 24.dp,
                    vertical = if (landscape) 4.dp else 12.dp
                )
                .fillMaxWidth()
        )
    }
}
