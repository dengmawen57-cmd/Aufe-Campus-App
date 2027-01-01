# 本模块不涉及反射/序列化，默认无需额外规则。
# 如宿主开启 R8 全量混淆，保留 JS 接口相关类即可（当前未使用 @JavascriptInterface）。
-keep class com.aufe.competition.** { *; }
