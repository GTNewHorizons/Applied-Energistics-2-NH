/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.client.gui.widgets;

import java.util.function.BiConsumer;

import net.minecraft.client.gui.Gui;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.AEBaseGui;
import appeng.client.gui.ScreenColor;

public class GuiScrollbar implements IScrollSource {

    private static final int THUMB_HEIGHT = 15;

    private static final String TRACK_TEXTURE = "guis/cpu_selector.png";
    private static final int TRACK_TEXTURE_X = 77;
    private static final int TRACK_TEXTURE_Y = 18;
    private static final int TRACK_TEXTURE_HEIGHT = 140;
    private static final int TRACK_WIDTH = 14;

    private String txtBase = "minecraft";
    private String txtFile = "gui/container/creative_inventory/tabs.png";
    private int txtShiftX = 232;
    private int txtShiftY = 0;

    private int displayX = 0;
    private int displayY = 0;
    private int width = 12;
    private int height = 16;
    private int pageSize = 1;

    private int maxScroll = 0;
    private int minScroll = 0;
    private int currentScroll = 0;
    private boolean visible = true;
    private boolean dragging;
    private int dragStartY;
    private int dragStartScroll;
    private int dragStartThumbTop;

    public void setTexture(final String base, final String file, final int shiftX, final int shiftY) {
        txtBase = base;
        txtFile = file;
        txtShiftX = shiftX;
        txtShiftY = shiftY;
    }

    public void draw(final AEBaseGui g) {
        draw(g, g::bindTexture);
    }

    public void draw(final Gui g, final BiConsumer<String, String> bindTexture) {
        if (!visible) {
            return;
        }
        bindTexture.accept(txtBase, txtFile);
        GL11.glColor4f(1.0f, 1.0f, 1.0f, 1.0f);

        if (this.getRange() == 0) {
            g.drawTexturedModalRect(
                    this.displayX,
                    this.displayY,
                    txtShiftX + this.width,
                    txtShiftY,
                    this.width,
                    THUMB_HEIGHT);
        } else {
            g.drawTexturedModalRect(this.displayX, getThumbTop(), txtShiftX, txtShiftY, this.width, THUMB_HEIGHT);
        }
    }

    public void drawTrack(final AEBaseGui g, final int offsetX, final int offsetY) {
        final int x = offsetX + this.displayX - 1;
        final int y = offsetY + this.displayY - 1;
        final int innerHeight = this.height;

        g.bindTexture(TRACK_TEXTURE);
        ScreenColor.setGuiColor();
        drawTrackPart(x, y, 1, TRACK_TEXTURE_Y, 1);
        drawTrackPart(x, y + 1, innerHeight, TRACK_TEXTURE_Y + 1, TRACK_TEXTURE_HEIGHT - 2);
        drawTrackPart(x, y + 1 + innerHeight, 1, TRACK_TEXTURE_Y + TRACK_TEXTURE_HEIGHT - 1, 1);
        ScreenColor.resetGuiColor();
    }

    private static void drawTrackPart(final int x, final int y, final int height, final int textureY,
            final int textureHeight) {
        Gui.func_152125_a(x, y, TRACK_TEXTURE_X, textureY, TRACK_WIDTH, textureHeight, TRACK_WIDTH, height, 256, 256);
    }

    private int getThumbTop() {
        return this.displayY + (this.currentScroll - this.minScroll) * (this.height - THUMB_HEIGHT) / this.getRange();
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    private int getRange() {
        return this.maxScroll - this.minScroll;
    }

    public int getLeft() {
        return this.displayX;
    }

    public GuiScrollbar setLeft(final int v) {
        this.displayX = v;
        return this;
    }

    public int getTop() {
        return this.displayY;
    }

    public GuiScrollbar setTop(final int v) {
        this.displayY = v;
        return this;
    }

    public int getWidth() {
        return this.width;
    }

    public GuiScrollbar setWidth(final int v) {
        this.width = v;
        return this;
    }

    public int getHeight() {
        return this.height;
    }

    public GuiScrollbar setHeight(final int v) {
        this.height = v;
        return this;
    }

    public void setRange(final int min, final int max, final int pageSize) {
        this.minScroll = min;
        this.maxScroll = max;
        this.pageSize = pageSize;

        if (this.minScroll > this.maxScroll) {
            this.maxScroll = this.minScroll;
        }

        this.applyRange();
    }

    private void applyRange() {
        this.currentScroll = Math.max(Math.min(this.currentScroll, this.maxScroll), this.minScroll);
    }

    @Override
    public int getCurrentScroll() {
        return this.currentScroll;
    }

    public void setCurrentScroll(final int currentScroll) {
        this.currentScroll = Math.max(Math.min(currentScroll, this.maxScroll), this.minScroll);
    }

    public boolean contains(final int x, final int y) {
        return x >= this.displayX && y >= this.displayY
                && x <= this.displayX + this.width
                && y <= this.displayY + this.height;
    }

    public void click(final AEBaseGui aeBaseGui, final int x, final int y) {
        click(x, y);
    }

    public void click(final int x, final int y) {
        dragging = false;
        if (this.getRange() <= 0 || this.height <= 0 || !this.contains(x, y)) {
            return;
        }
        final int thumbTop = getThumbTop();
        if (this.height <= THUMB_HEIGHT || y < thumbTop || y >= thumbTop + THUMB_HEIGHT) {
            setCurrentScroll(
                    this.minScroll + (int) Math.round((y - this.displayY) * (double) getRange() / this.height));
        }
        if (this.height > THUMB_HEIGHT) {
            dragging = true;
            dragStartY = y;
            dragStartScroll = this.currentScroll;
            dragStartThumbTop = getThumbTop();
        }
    }

    public void clickMove(final int y) {
        final int travel = this.height - THUMB_HEIGHT;
        if (this.getRange() == 0 || travel <= 0 || !dragging) {
            return;
        }
        final int deltaY = y - dragStartY;
        final int thumbTop = dragStartThumbTop + deltaY;
        if (deltaY < 0 && thumbTop <= this.displayY) {
            setCurrentScroll(this.minScroll);
        } else if (deltaY > 0 && thumbTop >= this.displayY + travel) {
            setCurrentScroll(this.maxScroll);
        } else {
            setCurrentScroll(dragStartScroll + (int) Math.round(deltaY * (double) getRange() / travel));
        }
    }

    public void release() {
        dragging = false;
    }

    public void wheel(int delta) {
        delta = Math.max(Math.min(-delta, 1), -1);
        this.currentScroll += delta * this.pageSize;
        this.applyRange();
    }
}
