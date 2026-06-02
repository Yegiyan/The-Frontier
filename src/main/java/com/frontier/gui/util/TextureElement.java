package com.frontier.gui.util;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

public class TextureElement 
{
    private Identifier textureID;
    private int x;
    private int y;
    private int width;
    private int height;
    private int rectX;
    private int rectY;
    private int rectWidth;
    private int rectHeight;
    private String tooltip;
    private float scaleX;
    private float scaleY;
    private boolean guiTexture;

    public TextureElement(Identifier textureID, int x, int y, int width, int height, int rectX, int rectY, int rectWidth, int rectHeight, String tooltip, float scaleX, float scaleY) 
    {
        this.textureID = textureID;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.rectX = rectX;
        this.rectY = rectY;
        this.rectWidth = rectWidth;
        this.rectHeight = rectHeight;
        this.tooltip = tooltip;
        this.scaleX = scaleX;
        this.scaleY = scaleY;
    }
    
    public TextureElement(Identifier textureID, int x, int y, int width, int height, String tooltip, float scaleX, float scaleY) 
    {
        this.textureID = textureID;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.tooltip = tooltip;
        this.scaleX = scaleX;
        this.scaleY = scaleY;
    }
    
    public TextureElement(Identifier textureID, int x, int y, int width, int height, float scaleX, float scaleY) 
    {
        this.textureID = textureID;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.scaleX = scaleX;
        this.scaleY = scaleY;
    }

    public static TextureElement guiTexture(Identifier textureID, int x, int y, int width, int height, String tooltip, float scaleX, float scaleY)
    {
        TextureElement element = new TextureElement(textureID, x, y, width, height, tooltip, scaleX, scaleY);
        element.guiTexture = true;
        return element;
    }

    public void draw(DrawContext context) 
    {
        if (guiTexture)
        {
            context.drawGuiTexture(textureID, x, y, getScaledWidth(), getScaledHeight());
            return;
        }

        context.getMatrices().push();
        context.getMatrices().translate(x, y, 0);
        context.getMatrices().scale(scaleX, scaleY, 1);
        context.drawTexture(textureID, 0, 0, 0, 0, width, height, width, height);
        context.getMatrices().pop();
    }
    
    public void drawRect(DrawContext context) 
    {
        if (guiTexture)
        {
            context.drawGuiTexture(textureID, x, y, getScaledWidth(), getScaledHeight());
            return;
        }

        context.getMatrices().push();
        context.getMatrices().translate(x, y, 0);
        context.getMatrices().scale(scaleX, scaleY, 1);
        context.drawTexture(textureID, 0, 0, rectX, rectY, width, height, rectWidth, rectHeight);
        context.getMatrices().pop();
    }
    
    public boolean isMouseOver(int mouseX, int mouseY) 
    {
        int scaledWidth = (int) (width * scaleX);
        int scaledHeight = (int) (height * scaleY);
        return mouseX >= x && mouseX < x + scaledWidth && mouseY >= y && mouseY < y + scaledHeight;
    }
    
    public void setToolTip(String tooltip) {
        this.tooltip = tooltip;
    }
    
    public String getToolTip() {
        return this.tooltip;
    }

    public Identifier getTexture() {
        return textureID;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getScaledWidth() {
        return (int) (width * scaleX);
    }

    public int getScaledHeight() {
        return (int) (height * scaleY);
    }
}
