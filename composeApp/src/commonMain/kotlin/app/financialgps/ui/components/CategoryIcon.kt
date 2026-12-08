package app.financialgps.ui.components

import app.financialgps.domain.CategoryType
import app.financialgps.resources.Res
import app.financialgps.resources.ph_plus_circle
import app.financialgps.resources.ph_dots_three_circle
import app.financialgps.resources.ph_film_strip
import app.financialgps.resources.ph_arrows_left_right
import app.financialgps.resources.ph_airplane_tilt
import app.financialgps.resources.ph_arrows_counter_clockwise
import app.financialgps.resources.ph_barbell
import app.financialgps.resources.ph_basket
import app.financialgps.resources.ph_book_open
import app.financialgps.resources.ph_bowl_food
import app.financialgps.resources.ph_briefcase
import app.financialgps.resources.ph_bus
import app.financialgps.resources.ph_cake
import app.financialgps.resources.ph_car
import app.financialgps.resources.ph_cloud
import app.financialgps.resources.ph_coffee
import app.financialgps.resources.ph_coins
import app.financialgps.resources.ph_device_mobile
import app.financialgps.resources.ph_drop
import app.financialgps.resources.ph_first_aid_kit
import app.financialgps.resources.ph_flame
import app.financialgps.resources.ph_fork_knife
import app.financialgps.resources.ph_game_controller
import app.financialgps.resources.ph_gas_pump
import app.financialgps.resources.ph_gift
import app.financialgps.resources.ph_graduation_cap
import app.financialgps.resources.ph_hamburger
import app.financialgps.resources.ph_hand_heart
import app.financialgps.resources.ph_house
import app.financialgps.resources.ph_laptop
import app.financialgps.resources.ph_lightning
import app.financialgps.resources.ph_moped
import app.financialgps.resources.ph_music_notes
import app.financialgps.resources.ph_package
import app.financialgps.resources.ph_paw_print
import app.financialgps.resources.ph_percent
import app.financialgps.resources.ph_popcorn
import app.financialgps.resources.ph_receipt
import app.financialgps.resources.ph_scissors
import app.financialgps.resources.ph_shield_check
import app.financialgps.resources.ph_shopping_bag
import app.financialgps.resources.ph_shopping_cart
import app.financialgps.resources.ph_sparkle
import app.financialgps.resources.ph_stethoscope
import app.financialgps.resources.ph_suitcase
import app.financialgps.resources.ph_t_shirt
import app.financialgps.resources.ph_television
import app.financialgps.resources.ph_train
import app.financialgps.resources.ph_trend_up
import app.financialgps.resources.ph_trophy
import app.financialgps.resources.ph_users
import app.financialgps.resources.ph_watch
import app.financialgps.resources.ph_wifi_high
import app.financialgps.resources.ph_wine
import app.financialgps.resources.ph_wrench
import org.jetbrains.compose.resources.DrawableResource

internal enum class CategoryIconGroup(val label: String) {
    FOOD_AND_DRINKS("Food & Drinks"),
    TRANSPORT("Transport & Vehicles"),
    BILLS_AND_UTILITIES("Bills & Utilities"),
    SHOPPING("Shopping & Personal Care"),
    HEALTH_AND_FAMILY("Health, Family & Social"),
    ENTERTAINMENT_AND_TRAVEL("Entertainment & Travel"),
    EDUCATION_WORK_AND_FINANCE("Education, Work & Finance"),
    INCOME("Income"),
}

internal enum class CategoryIcon(val key: String, val resource: DrawableResource, val group: CategoryIconGroup) {
    FORK_KNIFE("fork-knife", Res.drawable.ph_fork_knife, CategoryIconGroup.FOOD_AND_DRINKS),
    COFFEE("coffee", Res.drawable.ph_coffee, CategoryIconGroup.FOOD_AND_DRINKS),
    HAMBURGER("hamburger", Res.drawable.ph_hamburger, CategoryIconGroup.FOOD_AND_DRINKS),
    BOWL_FOOD("bowl-food", Res.drawable.ph_bowl_food, CategoryIconGroup.FOOD_AND_DRINKS),
    CAKE("cake", Res.drawable.ph_cake, CategoryIconGroup.FOOD_AND_DRINKS),
    WINE("wine", Res.drawable.ph_wine, CategoryIconGroup.FOOD_AND_DRINKS),
    SHOPPING_CART("shopping-cart", Res.drawable.ph_shopping_cart, CategoryIconGroup.FOOD_AND_DRINKS),
    BASKET("basket", Res.drawable.ph_basket, CategoryIconGroup.FOOD_AND_DRINKS),
    PACKAGE("package", Res.drawable.ph_package, CategoryIconGroup.FOOD_AND_DRINKS),

    MOPED("moped", Res.drawable.ph_moped, CategoryIconGroup.TRANSPORT),
    CAR("car", Res.drawable.ph_car, CategoryIconGroup.TRANSPORT),
    TRAIN("train", Res.drawable.ph_train, CategoryIconGroup.TRANSPORT),
    BUS("bus", Res.drawable.ph_bus, CategoryIconGroup.TRANSPORT),
    GAS_PUMP("gas-pump", Res.drawable.ph_gas_pump, CategoryIconGroup.TRANSPORT),
    WRENCH("wrench", Res.drawable.ph_wrench, CategoryIconGroup.TRANSPORT),

    HOUSE("house", Res.drawable.ph_house, CategoryIconGroup.BILLS_AND_UTILITIES),
    LIGHTNING("lightning", Res.drawable.ph_lightning, CategoryIconGroup.BILLS_AND_UTILITIES),
    DROP("drop", Res.drawable.ph_drop, CategoryIconGroup.BILLS_AND_UTILITIES),
    WIFI_HIGH("wifi-high", Res.drawable.ph_wifi_high, CategoryIconGroup.BILLS_AND_UTILITIES),
    DEVICE_MOBILE("device-mobile", Res.drawable.ph_device_mobile, CategoryIconGroup.BILLS_AND_UTILITIES),
    FLAME("flame", Res.drawable.ph_flame, CategoryIconGroup.BILLS_AND_UTILITIES),

    SHOPPING_BAG("shopping-bag", Res.drawable.ph_shopping_bag, CategoryIconGroup.SHOPPING),
    T_SHIRT("t-shirt", Res.drawable.ph_t_shirt, CategoryIconGroup.SHOPPING),
    SCISSORS("scissors", Res.drawable.ph_scissors, CategoryIconGroup.SHOPPING),
    WATCH("watch", Res.drawable.ph_watch, CategoryIconGroup.SHOPPING),
    SPARKLE("sparkle", Res.drawable.ph_sparkle, CategoryIconGroup.SHOPPING),

    FIRST_AID_KIT("first-aid-kit", Res.drawable.ph_first_aid_kit, CategoryIconGroup.HEALTH_AND_FAMILY),
    STETHOSCOPE("stethoscope", Res.drawable.ph_stethoscope, CategoryIconGroup.HEALTH_AND_FAMILY),
    BARBELL("barbell", Res.drawable.ph_barbell, CategoryIconGroup.HEALTH_AND_FAMILY),
    PAW_PRINT("paw-print", Res.drawable.ph_paw_print, CategoryIconGroup.HEALTH_AND_FAMILY),
    USERS("users", Res.drawable.ph_users, CategoryIconGroup.HEALTH_AND_FAMILY),
    HAND_HEART("hand-heart", Res.drawable.ph_hand_heart, CategoryIconGroup.HEALTH_AND_FAMILY),

    GAME_CONTROLLER("game-controller", Res.drawable.ph_game_controller, CategoryIconGroup.ENTERTAINMENT_AND_TRAVEL),
    POPCORN("popcorn", Res.drawable.ph_popcorn, CategoryIconGroup.ENTERTAINMENT_AND_TRAVEL),
    FILM_STRIP("film-strip", Res.drawable.ph_film_strip, CategoryIconGroup.ENTERTAINMENT_AND_TRAVEL),
    TELEVISION("television", Res.drawable.ph_television, CategoryIconGroup.ENTERTAINMENT_AND_TRAVEL),
    MUSIC_NOTES("music-notes", Res.drawable.ph_music_notes, CategoryIconGroup.ENTERTAINMENT_AND_TRAVEL),
    AIRPLANE_TILT("airplane-tilt", Res.drawable.ph_airplane_tilt, CategoryIconGroup.ENTERTAINMENT_AND_TRAVEL),
    SUITCASE("suitcase", Res.drawable.ph_suitcase, CategoryIconGroup.ENTERTAINMENT_AND_TRAVEL),

    BOOK_OPEN("book-open", Res.drawable.ph_book_open, CategoryIconGroup.EDUCATION_WORK_AND_FINANCE),
    GRADUATION_CAP("graduation-cap", Res.drawable.ph_graduation_cap, CategoryIconGroup.EDUCATION_WORK_AND_FINANCE),
    CLOUD("cloud", Res.drawable.ph_cloud, CategoryIconGroup.EDUCATION_WORK_AND_FINANCE),
    ARROWS_LEFT_RIGHT("arrows-left-right", Res.drawable.ph_arrows_left_right, CategoryIconGroup.EDUCATION_WORK_AND_FINANCE),
    DOTS_THREE_CIRCLE("dots-three-circle", Res.drawable.ph_dots_three_circle, CategoryIconGroup.EDUCATION_WORK_AND_FINANCE),
    RECEIPT("receipt", Res.drawable.ph_receipt, CategoryIconGroup.EDUCATION_WORK_AND_FINANCE),
    PERCENT("percent", Res.drawable.ph_percent, CategoryIconGroup.EDUCATION_WORK_AND_FINANCE),
    SHIELD_CHECK("shield-check", Res.drawable.ph_shield_check, CategoryIconGroup.EDUCATION_WORK_AND_FINANCE),
    GIFT("gift", Res.drawable.ph_gift, CategoryIconGroup.EDUCATION_WORK_AND_FINANCE),

    BRIEFCASE("briefcase", Res.drawable.ph_briefcase, CategoryIconGroup.INCOME),
    LAPTOP("laptop", Res.drawable.ph_laptop, CategoryIconGroup.INCOME),
    TROPHY("trophy", Res.drawable.ph_trophy, CategoryIconGroup.INCOME),
    TREND_UP("trend-up", Res.drawable.ph_trend_up, CategoryIconGroup.INCOME),
    PLUS_CIRCLE("plus-circle", Res.drawable.ph_plus_circle, CategoryIconGroup.INCOME),
    COINS("coins", Res.drawable.ph_coins, CategoryIconGroup.INCOME),
    ARROWS_COUNTER_CLOCKWISE("arrows-counter-clockwise", Res.drawable.ph_arrows_counter_clockwise, CategoryIconGroup.INCOME);

    val label: String
        get() = key.replace('-', ' ').replaceFirstChar(Char::uppercase)

    companion object {
        private val byKey = entries.associateBy(CategoryIcon::key)
        private val byGroup = entries.groupBy(CategoryIcon::group)
        private val legacyKeys = mapOf(
            "airplane" to AIRPLANE_TILT,
            "arrows-clockwise" to ARROWS_COUNTER_CLOCKWISE,
            "bank" to COINS,
            "credit-card" to PERCENT,
            "first-aid" to FIRST_AID_KIT,
            "heart" to HAND_HEART,
            "heartbeat" to STETHOSCOPE,
            "money" to COINS,
            "phone" to DEVICE_MOBILE,
            "scooter" to MOPED,
            "wallet" to COINS,
        )

        fun fromKey(key: String?): CategoryIcon = byKey[key] ?: legacyKeys[key] ?: FORK_KNIFE

        fun groupedFor(type: CategoryType): List<Pair<CategoryIconGroup, List<CategoryIcon>>> {
            val groups = if (type == CategoryType.INCOME) {
                listOf(CategoryIconGroup.INCOME) + CategoryIconGroup.entries.filterNot { it == CategoryIconGroup.INCOME }
            } else CategoryIconGroup.entries
            return groups.map { it to byGroup.getValue(it) }
        }
    }
}
