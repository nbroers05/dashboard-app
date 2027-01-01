package nl.nbroers.reageren

import androidx.compose.runtime.Composable
import nl.nbroers.reageren.logic.nextUp
import nl.nbroers.reageren.logic.shipWords
import nl.nbroers.reageren.ui.*

/** The setting that keeps which space was used last. */
const val SPACE = "space"

class Tab(val screen: Screen, val name: String, val icon: String, val content: @Composable (AppData, AppState, Actions) -> Unit)

/** A part of the app with its own bar at the bottom. [status]: the line in the list with spaces. [settings]: its part of Settings. */
class Space(val id: String, val name: String, val tabs: List<Tab>, val status: (AppData) -> String, val settings: @Composable (AppData, AppState, Actions) -> Unit) {
    val home get() = tabs.first().screen
}

/** Every space there is. A new one needs its tabs in Screen, and a place in this list; the rest follows. */
val SPACES = listOf(
    Space("dashboard", "Dashboard", listOf(
        Tab(Screen.TODAY, "Today", Icons.TODAY) { d, s, a -> TodayScreen(d, s, a) },
        Tab(Screen.PLANNER, "Planner", Icons.PLANNER) { d, s, a -> PlannerScreen(d, s, a) },
        Tab(Screen.DATA, "Data", Icons.DATA) { d, s, a -> DataScreen(d, s, a) },
    ), { d -> if (!d.calendar) "Your calendar is off" else nextUp(d.events, d.weather, d.now)?.title ?: "Nothing planned" }, { d, s, a -> DashboardSettings(d, s, a) }),
    Space("vinted", "Vinted", listOf(
        Tab(Screen.SHOP, "Home", Icons.HANGER) { d, s, a -> ShopScreen(d, s, a) },
        Tab(Screen.STOCK, "Stock", Icons.STOCK) { d, s, a -> StockScreen(d, s, a) },
        Tab(Screen.MONEY, "Money", Icons.MONEY) { d, s, a -> MoneyScreen(d, s, a) },
    ), { d -> if (!d.store.linked) "Not linked yet" else d.shop.shop?.let { shipWords(it.toShip) } ?: "Nothing from the PC yet" }, { d, s, a -> ShopSettings(d, s, a) }),
    Space("anime", "Anime", listOf(
        Tab(Screen.ANIME_WEEK, "Week", Icons.PLANNER) { d, s, a -> AnimeWeekScreen(d, s, a) },
        Tab(Screen.ANIME_LIST, "List", Icons.LIST) { d, s, a -> AnimeListScreen(d, s, a) },
        Tab(Screen.ANIME_SEASON, "Season", Icons.SEASON) { d, s, a -> AnimeSeasonScreen(d, s, a) },
        Tab(Screen.ANIME_MORE, "More", Icons.MORE) { d, s, a -> AnimeMoreScreen(d, s, a) },
    ), { d -> animeLine(d.anime, d.now) }, { d, s, a -> AnimeSettings(d, s, a) }),
)

/** null = a page behind the tabs, like Settings. */
fun spaceOf(screen: Screen): Space? = SPACES.firstOrNull { s -> s.tabs.any { it.screen == screen } }
fun spaceNamed(id: String?): Space = SPACES.firstOrNull { it.id == id } ?: SPACES.first()
