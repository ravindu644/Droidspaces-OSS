package com.droidspaces.app.ui.terminal.virtualkeys;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

public class VirtualKeysConstants {

  /** Aliases for the keys */
  public static final VirtualKeyDisplayMap CONTROL_CHARS_ALIASES =
      new VirtualKeyDisplayMap() {
        {
          put("ESCAPE", "ESC");
          put("CONTROL", "CTRL");
          put("SHFT", "SHIFT");
          put("RETURN", "ENTER"); // Technically different keys, but most applications won't see
          // the
          // difference
          put("FUNCTION", "FN");
          // no alias for ALT

          // Directions are sometimes written as first and last letter for brevety
          put("LT", "LEFT");
          put("RT", "RIGHT");
          put("DN", "DOWN");
          // put("UP", "UP"); well, "UP" is already two letters

          put("PAGEUP", "PGUP");
          put("PAGE_UP", "PGUP");
          put("PAGE UP", "PGUP");
          put("PAGE-UP", "PGUP");

          // no alias for HOME
          // no alias for END

          put("PAGEDOWN", "PGDN");
          put("PAGE_DOWN", "PGDN");
          put("PAGE-DOWN", "PGDN");

          put("DELETE", "DEL");
          put("BACKSPACE", "BKSP");

          // easier for writing in termux.properties
          put("BACKSLASH", "\\");
          put("QUOTE", "\"");
          put("APOSTROPHE", "'");
        }
      };
  /**
   * Defines the repetitive keys that can be passed to {@link
   * VirtualKeysView#setRepetitiveKeys(List)}.
   */
  public static List<String> PRIMARY_REPETITIVE_KEYS =
      Arrays.asList("UP", "DOWN", "LEFT", "RIGHT", "BKSP", "DEL");
  public static class VirtualKeyDisplayMap extends HashMap<String, String> {}

  /** How a key is written, for every key that is not written as itself. */
  public static final VirtualKeyDisplayMap DISPLAY =
      new VirtualKeyDisplayMap() {
        {
          put("ESC", "Esc");
          put("TAB", "Tab");
          put("CTRL", "Ctrl");
          put("ALT", "Alt");
          put("HOME", "Home");
          put("END", "End");
          put("PGUP", "PgUp");
          put("PGDN", "PgDn");
          put("LEFT", "\u2190");
          put("RIGHT", "\u2192");
          put("UP", "\u2191");
          put("DOWN", "\u2193");
        }
      };
}
