package dev.minimal.launcher

import dev.minimal.launcher.data.Cmd
import dev.minimal.launcher.data.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceParseTest {
    private fun p(s: String) = Voice.parse(s)

    @Test fun open() {
        assertEquals(Cmd.Open("телеграм"), p("Открой Телеграм"))
        assertEquals(Cmd.Open("anki"), p("запусти приложение Anki"))
        assertEquals(Cmd.Open("youtube"), p("open YouTube"))
    }

    @Test fun radioAndTorch() {
        assertEquals(Cmd.Radio(true), p("включи радио"))
        assertEquals(Cmd.Radio(false), p("выключи музыку"))
        assertEquals(Cmd.Radio(true), p("play some music"))
        assertEquals(Cmd.Torch(null), p("фонарик"))
        assertEquals(Cmd.Torch(false), p("выключи фонарик"))
        assertEquals(Cmd.Torch(true), p("включи фонарик"))
    }

    @Test fun alarm() {
        assertEquals(Cmd.Alarm(7, 30), p("поставь будильник на 7:30"))
        assertEquals(Cmd.Alarm(8, 0), p("разбуди в 8 утра"))
        assertEquals(Cmd.Alarm(21, 0), p("будильник на 9 вечера"))
        assertEquals(Cmd.Alarm(6, 15), p("будильник на шесть пятнадцать"))
        assertEquals(Cmd.Alarm(7, 45), p("set an alarm for 7 45"))
        assertEquals(Cmd.Alarm(19, 0), p("alarm at 7 pm"))
    }

    @Test fun timer() {
        assertEquals(Cmd.Timer(600), p("таймер на 10 минут"))
        assertEquals(Cmd.Timer(1800), p("засеки полчаса"))
        assertEquals(Cmd.Timer(1500), p("таймер на двадцать пять минут"))
        assertEquals(Cmd.Timer(30), p("таймер 30 секунд"))
        assertEquals(Cmd.Timer(4800), p("timer for 1 hour 20 minutes"))
    }

    @Test fun blockAndCall() {
        assertEquals(Cmd.Block("инстаграм", 60), p("заблокируй инстаграм на час"))
        assertEquals(Cmd.Block("youtube", 120), p("block youtube for 2 hours"))
        assertEquals(Cmd.Block("тикток", 30), p("заблокируй тикток на 30 минут"))
        assertEquals(Cmd.Call("маме"), p("позвони маме"))
        assertEquals(Cmd.Call("ivan"), p("call Ivan"))
        assertTrue(p("заблокируй экран") is Cmd.Global)
        assertTrue(p("уведомления") is Cmd.Global)
    }

    @Test fun soundsLike() {
        assertTrue(Voice.similarity("телеграм", "Telegram") > 0.9)
        assertTrue(Voice.similarity("ютуб", "YouTube") > 0.6)
        assertTrue(Voice.similarity("инстаграм", "Instagram") > 0.9)
        assertTrue(Voice.similarity("хром", "Chrome") > 0.6)
        assertTrue(Voice.similarity("ватсап", "WhatsApp") > 0.6)
        assertTrue(Voice.similarity("анки", "AnkiDroid") > 0.8)
        assertTrue(Voice.similarity("маме", "Мама") > 0.9)
        assertTrue(Voice.similarity("телеграм", "Calendar") < 0.6)
        assertTrue(Voice.similarity("ютуб", "YouTube Music") < Voice.similarity("ютуб", "YouTube"))
    }
}
