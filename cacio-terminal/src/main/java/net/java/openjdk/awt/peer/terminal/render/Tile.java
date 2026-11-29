/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal.render;

import java.awt.Rectangle;


/**
 * A block of cells sent as a unit, and the screen pixels under it.
 *
 * @param index stable for one geometry, kitty uses it as the image id
 * @param col first cell, 0 based
 * @param row first cell, 0 based
 * @param cols cells covered, the last ones maybe in part
 * @param rows cells covered, the last ones maybe in part
 * @param rect screen pixels
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public record Tile(int index, int col, int row, int cols, int rows, Rectangle rect) {
}
