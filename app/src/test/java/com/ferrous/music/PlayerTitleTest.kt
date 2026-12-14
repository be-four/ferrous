package com.ferrous.music

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTitleTest {
    @Test fun keepsRecordingEditionSeparateFromFilm() {
        assertEquals(PlayerTitle("Pani Da Rang (Male)", "Vicky Donor"),
            PlayerTitle.parse("Pani Da Rang (Male) (From \"Vicky Donor\")"))
    }

    @Test fun removesFilmBeforeAcousticEdition() {
        assertEquals("Kasoor - Acoustic", PlayerTitle.parse("""Kasoor (From "Dhamaka") - Acoustic""").song)
    }

    @Test fun preservesTitlesWithoutFilmCredits() {
        assertEquals(PlayerTitle("Haan Tu Hain (Live)"), PlayerTitle.parse("Haan Tu Hain (Live)"))
        assertEquals(PlayerTitle("From the Start"), PlayerTitle.parse("From the Start"))
    }

    @Test fun recognisesSquareBracketsAndCurlyQuotes() {
        assertEquals(PlayerTitle("Tum Ho Toh", "Saiyaara"),
            PlayerTitle.parse("Tum Ho Toh [from “Saiyaara”]"))
    }
}
