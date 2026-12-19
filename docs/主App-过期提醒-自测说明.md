# 主 App 过期提醒 · 自测与权限降级说明

- 主 App 版本：v1.2（versionCode 3）
- 完成日期：2026-12-19
- 对应题目：B6 菜谱 / 冰箱管理
- 关联功能：每日过期提醒、Android 13+ 通知权限、拒绝权限后的 App 内提醒

## 1. 功能说明

- 使用 **WorkManager** 每天执行一次后台检查，读取主 App 的 Room 数据库 `food_table`；
- 提醒范围：已过期的食材，以及剩余天数在 0～3 天内的食材；
- 点击通知回到主 App，通知使用固定 ID，重复检查不会堆叠多条相同通知；
- 食材全部处理完后，下一次检查会自动清除旧通知；
- 「我的」页面新增「每日食材提醒」开关、「立即检查」按钮和当前权限状态；
- 首页在存在临期/过期食材时显示 App 内提醒卡片，点击「去处理」跳到食材列表。

## 2. 实现结构

| 文件 | 作用 |
| --- | --- |
| `reminder/ExpiryReminderRules.kt` | 纯规则：计算已过期、3 天内到期、正常和日期无效食材 |
| `reminder/ExpiryReminderNotifier.kt` | 读取数据库、创建通知渠道、发送/取消通知、检查权限 |
| `reminder/ExpiryReminderWorker.kt` | WorkManager 的 `CoroutineWorker`，异常时返回 retry |
| `reminder/ExpiryReminderScheduler.kt` | 注册唯一的 24 小时周期任务，支持开启/取消 |
| `reminder/ReminderPreferences.kt` | 保存提醒开关，默认开启 |
| `FridgeApplication.kt` | 应用启动时保证提醒任务已注册 |
| `FoodDao.kt` | 新增一次性查询 `getAllFoodOnce()` 给后台任务使用 |
| `MainActivity.kt` | 权限申请、首页降级提醒、我的页面开关和立即检查 |
| `ic_notification_reminder.xml` | 通知栏白色铃铛小图标 |

`app/build.gradle.kts` 新增依赖：`androidx.work:work-runtime-ktx:2.10.0`。

## 3. 权限流程与降级

1. Android 13（API 33）及以上首次进入主 App 时，如果提醒处于开启状态，会弹出 `POST_NOTIFICATIONS` 系统权限申请。
2. 用户允许：保存开关状态，注册/保留每日 WorkManager 任务。
3. 用户拒绝：不崩溃，关闭提醒开关，取消 WorkManager 任务并清除待显示通知；首页仍然显示临期/过期食材的 App 内提醒卡片。
4. 之后可以在「我的」页面重新打开开关，再次请求权限。
5. Android 7.0–12 不申请通知权限，直接使用通知。

通知渠道：`expiry_reminders`，名称「食材过期提醒」，重要性为 HIGH。

## 4. 自测记录

环境：Pixel 7 AVD，Android 14（API 34），冷启动。

1. **首次启动权限申请**：弹出 “Allow 冰箱管家 to send you notifications?”；允许后权限状态变为已授予。

   ![首次通知权限申请](images/reminder-permission.png)

2. **首页降级提醒**：在数据库临时加入 1 条已过期、1 条 3 天内到期的食材后，首页出现「有 2 种食材需要处理」卡片，点击「去处理」可进入食材页。

   ![首页临期提醒](images/reminder-home.png)

3. **我的页面提醒开关**：「每日食材提醒」开关和「立即检查」按钮正常显示；开关开启时提示每天检查一次。

   ![我的页面提醒卡片](images/reminder-my-card.png)

4. **通知发送**：点击「立即检查」后，通知栏出现提醒：
   - 标题：`冰箱提醒：2 种食材需要处理`
   - 文本：`已过期 1 种，3 天内到期 1 种`
   - 展开内容：`已过期：TEST_EXPIRED（过期 2 天）`、`3 天内到期：TEST_SOON（剩余 1 天）`

   ![通知栏提醒](images/reminder-notification.png)

5. **WorkManager 后台任务验证**：
   - `dumpsys jobscheduler` 中可以看到 `com.example.ffridge` 的 WorkManager 任务；
   - 在启用提醒后，Worker 日志显示 `Worker result SUCCESS`，并成功读取 Room 中的测试数据发送通知；
   - 周期任务为 24 小时一次，使用唯一任务名避免重复注册。

6. **权限拒绝验证**：撤销 `POST_NOTIFICATIONS` 并重新启动后，仍会弹出权限申请；选择拒绝后提醒开关关闭，提示「未授予通知权限，已改为 App 内提醒」，首页 App 内提醒仍然可见。

7. **数据清理**：以上测试使用临时食材数据，测试结束后已恢复为测试前的数据库（只保留原有的 1 条土豆），并进行一次检查清除了测试通知。

## 5. 单元测试

新增 `ExpiryReminderRulesTest`，3 个测试全部通过：

- 已过期、今天到期、3 天后到期、4 天后到期和无效日期的分类；
- 通知标题、摘要和详细文案中的食材名称与天数；
- 没有临期食材时的空结果。

运行全部单元测试：20 个测试通过，0 失败。

## 6. 已知限制

- WorkManager 的周期任务是近似的，不保证精确到某天某个整点；系统省电或后台限制可能让提醒延后；
- 需要用户至少启动过一次主 App 才会注册任务；如果用户在系统设置中强行停止 App，后台任务也可能暂停；
- 目前没有“自定义提醒时间”“只提醒某类食材”或“每条食材单独开关”的设置；
- 通知中的数量单位是“种”，与看板和统计口径一致，不是物品总件数；
- App 内提醒卡片只会在首页显示，不依赖通知权限。

## 7. 版本与提交记录

- 主 App v1.2（versionCode 3）
- `390ce1c feat: 新增每日过期提醒和通知权限处理`
- `27bf1c3 test: 补充过期提醒规则单元测试`
