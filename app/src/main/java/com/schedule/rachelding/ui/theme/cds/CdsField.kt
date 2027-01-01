package com.schedule.rachelding.ui.theme.cds

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/**
 * CDS 输入框。
 *
 * Material 的 `OutlinedTextField` 在弹层里太重（描边 + 标签占位 + 内边距大），
 * 和 CDS 的卡片密度不是一个体系。这里是「浅底 + 发丝边 + 光标走品牌色」的紧凑款，
 * 弹层与页面里的单行输入都用它。
 */
@Composable
fun CdsField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
) {
    val shape = RoundedCornerShape(CdsRadius.lg)
    Box(
        modifier
            .heightIn(min = 46.dp)
            .clip(shape)
            .background(CdsSurface.s1)
            .border(0.5.dp, CdsBorder.normal, shape)
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = CdsType.body, color = CdsText.disabled)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            enabled = enabled,
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            textStyle = TextStyle(color = CdsText.primary, fontSize = CdsType.body),
            cursorBrush = SolidColor(CdsBrand.fill),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
