package com.tuvin.pixelautomations.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cake
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Commute
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/** The colour of a card. It runs from [top] down to [bottom], where the white name stands. */
class Shades(top: Long, bottom: Long) {
    val top = Color(top)
    val bottom = Color(bottom)
}

/**
 * The colours a card or a symbol can have. [solid] is for a symbol by itself, or the small square behind a white one. A
 * card has the [usual] shades, or the [strong] ones while the phone is set to more contrast.
 */
enum class Hue(val label: String, val solid: Color, val usual: Shades, val strong: Shades) {
    RED("Red", Color(0xFFF53B30), Shades(0xFFF36F74, 0xFFF2585E), Shades(0xFFD53C47, 0xFFC42A39)),
    ORANGE("Orange", Color(0xFFE86F00), Shades(0xFFF7733E, 0xFFE36129), Shades(0xFFCC4B06, 0xFFB64100)),
    AMBER("Amber", Color(0xFFD47F00), Shades(0xFFDB8724, 0xFFC77600), Shades(0xFFAB6400, 0xFF985900)),
    YELLOW("Yellow", Color(0xFFC68600), Shades(0xFFC69200, 0xFFB08100), Shades(0xFF976E00, 0xFF866200)),
    GREEN("Green", Color(0xFF24A544), Shades(0xFF03B33D, 0xFF009F35), Shades(0xFF00882C, 0xFF007926)),
    TEAL("Teal", Color(0xFF0F97AE), Shades(0xFF00AF8F, 0xFF009B7F), Shades(0xFF00856C, 0xFF007660)),
    CYAN("Turquoise", Color(0xFF00A3B8), Shades(0xFF00AABE, 0xFF0097A9), Shades(0xFF008191, 0xFF007381)),
    BLUE("Blue", Color(0xFF007AFF), Shades(0xFF00A4E9, 0xFF0092D0), Shades(0xFF007DB3, 0xFF006E9F)),
    INDIGO("Indigo", Color(0xFF5856D6), Shades(0xFF5874CA, 0xFF3D5EC2), Shades(0xFF3D5EC2, 0xFF3D5EC2)),
    PURPLE("Purple", Color(0xFFA550D8), Shades(0xFF9265C8, 0xFF7D47BD), Shades(0xFF7D47BD, 0xFF7D47BD)),
    LILAC("Lilac", Color(0xFFB45FDB), Shades(0xFFB671E2, 0xFFB06BDC), Shades(0xFF9B57C6, 0xFF8D48B6)),
    PINK("Pink", Color(0xFFF0307A), Shades(0xFFE571C3, 0xFFD15FB1), Shades(0xFFBA4A9C, 0xFFAB3C8D)),
    GREY("Grey", Color(0xFF85858B), Shades(0xFF9099A3, 0xFF7E8994), Shades(0xFF6C7681, 0xFF5E6973)),
    SAGE("Sage", Color(0xFF7C8A7D), Shades(0xFF929E93, 0xFF849286), Shades(0xFF68766A, 0xFF5A685C)),
    TAUPE("Taupe", Color(0xFF8E7B75), Shades(0xFF9B8F8B, 0xFF8F817D), Shades(0xFF7A6C68, 0xFF6C5E5A)),
    ;

    companion object {
        fun named(name: String?): Hue? = entries.firstOrNull { it.name == name }

        // Next to each other and below each other, no two of them look alike.
        private val turns = listOf(BLUE, GREEN, CYAN, ORANGE, PURPLE, PINK, RED, INDIGO, TEAL, LILAC)

        /** The colour of a card for which none was picked. */
        fun byTurns(id: Long): Hue = turns[(id - 1).mod(turns.size)]

        /** As on the iPhone, each new card gets the next colour. [last]: that of the newest one so far. */
        fun after(last: Hue?): Hue = turns[(turns.indexOf(last) + 1) % turns.size]
    }
}

/** A symbol that can be picked for a card. [name] is what is saved, [label] what a screen reader says. */
class Symbol(val name: String, val label: String, val icon: ImageVector)

object Symbols {
    val all: List<Symbol> = listOf(
        Symbol("shortcut", "Layers", Glyphs.Stack),
        Symbol("clock", "Clock", Icons.Rounded.WatchLater),
        Symbol("alarm", "Alarm clock", Icons.Rounded.Alarm),
        Symbol("timer", "Stopwatch", Icons.Rounded.Timer),
        Symbol("moon", "Moon", Icons.Rounded.Bedtime),
        Symbol("sun", "Sun", Icons.Rounded.WbSunny),
        Symbol("calendar", "Calendar", Icons.Rounded.CalendarToday),
        Symbol("house", "House", Icons.Rounded.Home),
        Symbol("work", "Briefcase", Icons.Rounded.Work),
        Symbol("school", "School", Icons.Rounded.School),
        Symbol("place", "Map pin", Icons.Rounded.Place),
        Symbol("car", "Car", Icons.Rounded.DirectionsCar),
        Symbol("transit", "Bus and car", Icons.Rounded.Commute),
        Symbol("walk", "Walking", Icons.AutoMirrored.Rounded.DirectionsWalk),
        Symbol("bike", "Bicycle", Icons.AutoMirrored.Rounded.DirectionsBike),
        Symbol("plane", "Plane", Icons.Rounded.Flight),
        Symbol("bell", "Bell", Icons.Rounded.Notifications),
        Symbol("chat", "Speech bubble", Icons.AutoMirrored.Rounded.Chat),
        Symbol("mail", "Envelope", Icons.Rounded.Email),
        Symbol("phone", "Handset", Icons.Rounded.Call),
        Symbol("person", "Person", Icons.Rounded.Person),
        Symbol("people", "People", Icons.Rounded.Group),
        Symbol("heart", "Heart", Icons.Rounded.Favorite),
        Symbol("star", "Star", Icons.Rounded.Star),
        Symbol("bolt", "Lightning", Icons.Rounded.Bolt),
        Symbol("bulb", "Light bulb", Icons.Rounded.Lightbulb),
        Symbol("power", "Power button", Icons.Rounded.PowerSettingsNew),
        Symbol("battery", "Battery", Icons.Rounded.BatteryChargingFull),
        Symbol("music", "Musical note", Icons.Rounded.MusicNote),
        Symbol("play", "Play", Icons.Rounded.PlayArrow),
        Symbol("speaker", "Loudspeaker", Icons.AutoMirrored.Rounded.VolumeUp),
        Symbol("headphones", "Headphones", Icons.Rounded.Headphones),
        Symbol("mic", "Microphone", Icons.Rounded.Mic),
        Symbol("camera", "Camera", Icons.Rounded.PhotoCamera),
        Symbol("photo", "Picture", Icons.Rounded.Image),
        Symbol("tv", "TV", Icons.Rounded.Tv),
        Symbol("game", "Game controller", Icons.Rounded.SportsEsports),
        Symbol("book", "Book", Icons.AutoMirrored.Rounded.MenuBook),
        Symbol("coffee", "Coffee", Icons.Rounded.LocalCafe),
        Symbol("food", "Knife and fork", Icons.Rounded.Restaurant),
        Symbol("cart", "Shopping cart", Icons.Rounded.ShoppingCart),
        Symbol("card", "Bank card", Icons.Rounded.CreditCard),
        Symbol("gift", "Gift", Icons.Rounded.CardGiftcard),
        Symbol("cake", "Cake", Icons.Rounded.Cake),
        Symbol("dumbbell", "Dumbbell", Icons.Rounded.FitnessCenter),
        Symbol("paw", "Paw", Icons.Rounded.Pets),
        Symbol("leaf", "Leaf", Icons.Rounded.Eco),
        Symbol("cloud", "Cloud", Icons.Rounded.Cloud),
        Symbol("umbrella", "Umbrella", Icons.Rounded.Umbrella),
        Symbol("thermometer", "Thermometer", Icons.Rounded.Thermostat),
        Symbol("fire", "Fire", Icons.Rounded.LocalFireDepartment),
        Symbol("lock", "Padlock", Icons.Rounded.Lock),
        Symbol("key", "Key", Icons.Rounded.Key),
        Symbol("shield", "Shield", Icons.Rounded.Security),
        Symbol("wifi", "Wi-Fi", Icons.Rounded.Wifi),
        Symbol("bluetooth", "Bluetooth", Icons.Rounded.Bluetooth),
        Symbol("tag", "NFC tag", Icons.Rounded.Nfc),
    )

    fun named(name: String?): ImageVector? = all.firstOrNull { it.name == name }?.icon
}
