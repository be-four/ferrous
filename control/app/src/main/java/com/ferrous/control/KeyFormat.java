package com.ferrous.control;
final class KeyFormat {
 static boolean valid(String value, boolean optional) {
 return (optional && value.isEmpty()) || value.matches("[0-9a-f]{64}");
 }
}