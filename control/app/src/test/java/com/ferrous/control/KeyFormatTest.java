package com.ferrous.control;
import org.junit.Test;
import static org.junit.Assert.*;
public class KeyFormatTest {
 @Test public void rejectsMaskAndWrongLength(){assertFalse(KeyFormat.valid("*".repeat(64),false));assertFalse(KeyFormat.valid("FERROUS_ADMIN_READ_KEY",false));assertFalse(KeyFormat.valid("a".repeat(63),false));}
 @Test public void acceptsGeneratedKey(){assertTrue(KeyFormat.valid("a1".repeat(32),false));assertTrue(KeyFormat.valid("",true));assertFalse(KeyFormat.valid("",false));}
}