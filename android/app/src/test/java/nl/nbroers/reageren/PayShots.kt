package nl.nbroers.reageren

import org.junit.Test
import org.robolectric.annotation.Config

@Config(sdk = [34], qualifiers = "w412dp-h2520dp-xxhdpi")
class PayShots : AppTest() {
    @Test fun day() = show("pay-day", go = Screen.PAY)
    @Test fun evening() = show("pay-evening", Sample.data("2026-12-18T22:10", true), Screen.PAY)
}
