package cn.aufe.campus.ujing.ui.ujing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.aufe.campus.ujing.ui.common.AppAlertDialog
import cn.aufe.campus.ujing.ui.common.CdsDialogButton
import cn.aufe.campus.ujing.ui.theme.FillFaint
import cn.aufe.campus.ujing.ui.theme.InkDark
import cn.aufe.campus.ujing.ui.theme.InkGray
import cn.aufe.campus.ujing.ui.theme.InkMid
import cn.aufe.campus.ujing.ui.theme.IsDark
import cn.aufe.campus.ujing.ui.theme.cds.CdsBorder
import cn.aufe.campus.ujing.ui.theme.cds.CdsButtonVariant
import cn.aufe.campus.ujing.ui.theme.cds.CdsIcons
import cn.aufe.campus.ujing.ui.theme.cds.CdsRadius
import cn.aufe.campus.ujing.ui.theme.cds.CdsRole
import cn.aufe.campus.ujing.ui.theme.cds.CdsSpace
import cn.aufe.campus.ujing.ui.theme.cds.CdsType
import kotlinx.coroutines.delay

/**
 * U净 手机号登录。
 *
 * 与 Tgu 内的教务登录完全隔离：U净 是消费账号，走自己的网关与 token。
 * 验证码 60 秒倒计时，支持语音验证码兜底。
 */
@Composable
internal fun UJingLoginDialog(s: UJingUiState, model: UJingViewModel) {
    val phoneFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    AppAlertDialog(
        onDismissRequest = { if (!s.loginBusy) model.closeLogin() },
        dismissEnabled = !s.loginBusy,
        icon = {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(CdsRadius.xl)).background(UJingSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(CdsIcons.PhoneAndroid, null, tint = UJingInk, modifier = Modifier.size(22.dp))
            }
        },
        title = { Text("登录 U净") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
                Text(
                    "使用 U净 手机号登录，用于取水、洗浴、吹风与洗衣",
                    fontSize = CdsType.bodySm, lineHeight = 18.sp, color = InkMid,
                )

                // 手机号
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CdsRadius.xl))
                        .background(if (IsDark) Color.White.copy(alpha = 0.06f) else FillFaint)
                        .border(0.5.dp, CdsBorder.hairline, RoundedCornerShape(CdsRadius.xl))
                        .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.md),
                ) {
                    if (s.loginPhone.isEmpty()) Text("手机号", fontSize = CdsType.title, color = InkGray)
                    BasicTextField(
                        value = s.loginPhone,
                        onValueChange = model::setLoginPhone,
                        singleLine = true,
                        enabled = !s.loginBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        textStyle = TextStyle(fontSize = CdsType.title, color = InkDark),
                        cursorBrush = SolidColor(UJingInk),
                        modifier = Modifier.fillMaxWidth().focusRequester(phoneFocus),
                    )
                }

                // 验证码 + 发送按钮
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(CdsRadius.xl))
                            .background(if (IsDark) Color.White.copy(alpha = 0.06f) else FillFaint)
                            .border(0.5.dp, CdsBorder.hairline, RoundedCornerShape(CdsRadius.xl))
                            .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.md),
                    ) {
                        if (s.loginCaptcha.isEmpty()) Text("短信验证码", fontSize = CdsType.title, color = InkGray)
                        BasicTextField(
                            value = s.loginCaptcha,
                            onValueChange = model::setLoginCaptcha,
                            singleLine = true,
                            enabled = !s.loginBusy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = TextStyle(fontSize = CdsType.title, color = InkDark, letterSpacing = 2.sp),
                            cursorBrush = SolidColor(UJingInk),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.width(CdsSpace.sm))
                    Column(
                        Modifier
                            .width(96.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(CdsRadius.xl))
                            .background(
                                if (s.captchaCountdown > 0 || s.loginBusy) InkGray.copy(alpha = 0.15f) else UJingSoft
                            )
                            .clickable(enabled = s.captchaCountdown == 0 && !s.loginBusy) {
                                model.sendCaptcha()
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            if (s.captchaCountdown > 0) "${s.captchaCountdown}s" else "获取验证码",
                            fontSize = CdsType.bodySm,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            color = if (s.captchaCountdown > 0) InkGray else UJingInk,
                        )
                    }
                }

                if (s.loginError != null) {
                    Text(s.loginError, fontSize = CdsType.bodySm, lineHeight = 18.sp, color = CdsRole.danger)
                }

                Text(
                    "收不到短信？用语音验证码",
                    fontSize = CdsType.caption, color = UJingInk,
                    modifier = Modifier
                        .clip(RoundedCornerShape(CdsRadius.lg))
                        .clickable(enabled = s.captchaCountdown == 0 && !s.loginBusy) {
                            model.sendCaptcha(voice = true)
                        }
                        .padding(vertical = CdsSpace.xs),
                )
            }
        },
        dismissButton = {
            CdsDialogButton("取消", onClick = { model.closeLogin() }, enabled = !s.loginBusy)
        },
        confirmButton = {
            CdsDialogButton(
                text = "登录",
                onClick = model::doLogin,
                variant = CdsButtonVariant.Primary,
                enabled = s.loginPhone.length == 11 && s.loginCaptcha.isNotBlank(),
                loading = s.loginBusy,
            )
        },
    )

    // 弹层是一个新建的 Window：首帧时窗口还没拿到焦点，此时 requestFocus 会静默失败，
    // 表现就是「点开弹窗键盘不出来」。等窗口拿到焦点后再请求一次，并显式让键盘升起。
    LaunchedEffect(Unit) {
        delay(160)
        runCatching { phoneFocus.requestFocus() }
        keyboard?.show()
    }
}
