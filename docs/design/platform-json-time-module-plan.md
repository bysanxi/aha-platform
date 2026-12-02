# 平台 JSON 日期时间的读写约定

## 默认格式

`aha-framework-core` 中的 `JacksonUtils.createJavaTimeModule()` 为每次调用创建一个标准 Jackson 2 `JavaTimeModule`。平台 Web Mapper 和工具 Mapper 各取一个模块，使用 `TimeConstants` 中的格式成对注册本地日期时间的序列化器和反序列化器。

| Java 类型 | 平台 Web Mapper | JacksonUtils 工具 Mapper |
| --- | --- | --- |
| `LocalDate` | `yyyy-MM-dd` | `yyyy-MM-dd` |
| `LocalTime` | `HH:mm:ss` | `HH:mm:ss` |
| `LocalDateTime` | `yyyy-MM-dd HH:mm:ss` | `yyyy-MM-dd HH:mm:ss` |
| `Instant` | ISO-8601，保留小数秒 | 按默认时区写出本地时间，精确到秒。可读本地秒级文本和 ISO-8601 |
| `java.util.Date` | 由 `spring.jackson.date-format` 指定，默认 `yyyy-MM-dd HH:mm:ss` | `yyyy-MM-dd HH:mm:ss` |

例如，在默认时区为 `Asia/Shanghai` 时，同一 `Instant` 在 Web Mapper 中写为 `"2026-11-28T05:28:22.257Z"`，在工具 Mapper 中写为 `"2026-11-28 13:28:22"`。工具 Mapper 按进程默认时区解释无偏移的时间文本。读回这段文本得到 `2026-11-28T05:28:22Z`，精度为秒。

## 模块注册与接入

每个 Mapper 注册一个标准 `JavaTimeModule`，并在该模块中配置本地日期时间格式。工具 Mapper 在注册前为 `Instant` 添加本地秒级格式处理器。

接入系统如需单独约定持久化格式，可为专用 Mapper 命名，并在读写组件上通过 `@Qualifier` 显式注入。同一数据格式的读写组件使用同一个 Mapper。HTTP 和 Feign 的传输格式以实际使用的消息转换器为准。

## 测试覆盖

`PlatformJsonTimeTest` 覆盖两类 Mapper 的本地日期时间往返、Web 的毫秒精度、工具 Mapper 对本地秒级文本和 ISO-8601 的解析，以及 `spring.jackson.date-format` 对 `java.util.Date` 的作用。
