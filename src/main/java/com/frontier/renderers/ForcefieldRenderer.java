package com.frontier.renderers;

import java.util.Set;

import org.joml.Matrix4f;

import com.frontier.Frontier;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

public class ForcefieldRenderer
{
	private static final Identifier FORCEFIELD_TEXTURE = Identifier.of("minecraft", "textures/misc/forcefield.png");
	private static final float TEXTURE_SCROLL_SPEED = 200.0f;
	private static final float BORDER_FACE_OFFSET = 0.002f;
	//private static final int BORDER_HEIGHT = 3;

	private static final float R = 130;
	private static final float G = 195;
	private static final float B = 255;
	private static final float A = 1.0f;

	public static void drawForcefield(MinecraftClient client, MatrixStack matrixStack, PlayerEntity leader, Set<ChunkPos> territory, int yLevelRange, Camera camera)
	{
		if (client.world == null || territory == null || territory.isEmpty() || yLevelRange < 0)
			return;

		BlockPos leaderPos = leader.getBlockPos();
		int leaderY = leaderPos.getY();
		int[] yLevels = new int[yLevelRange * 2 + 1];
		for (int i = 0; i <= yLevelRange * 2; i++)
			yLevels[i] = leaderY - yLevelRange + i;

		RenderSystem.setShader(GameRenderer::getPositionTexProgram);
		RenderSystem.setShaderTexture(0, FORCEFIELD_TEXTURE);
		RenderSystem.enableBlend();
		RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.setShaderColor(convertRGB(R), convertRGB(G), convertRGB(B), A);

		Tessellator tessellator = Tessellator.getInstance();
		BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE);
		long gameTime = client.world.getTime();
		float textureOffset = (gameTime % 1000) / TEXTURE_SCROLL_SPEED;

		for (ChunkPos chunkPos : territory)
		{
			drawChunkSide(buffer, matrixStack, client, territory, chunkPos, Direction.WEST, yLevels, textureOffset, camera);
			drawChunkSide(buffer, matrixStack, client, territory, chunkPos, Direction.EAST, yLevels, textureOffset, camera);
			drawChunkSide(buffer, matrixStack, client, territory, chunkPos, Direction.NORTH, yLevels, textureOffset, camera);
			drawChunkSide(buffer, matrixStack, client, territory, chunkPos, Direction.SOUTH, yLevels, textureOffset, camera);
		}

		BuiltBuffer builtBuffer = buffer.endNullable();
		if (builtBuffer != null)
			BufferRenderer.drawWithGlobalProgram(builtBuffer);

		RenderSystem.depthMask(true);
		RenderSystem.disableBlend();
		RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
	}

	private static void drawChunkSide(BufferBuilder buffer, MatrixStack matrixStack, MinecraftClient client, Set<ChunkPos> territory, ChunkPos chunkPos, Direction direction, int[] yLevels, float textureOffset, Camera camera)
	{
		ChunkPos neighbor = new ChunkPos(chunkPos.x + direction.getOffsetX(), chunkPos.z + direction.getOffsetZ());
		if (territory.contains(neighbor))
			return;

		for (int y : yLevels)
		{
			for (int i = 0; i < 16; i++)
			{
				BlockPos pos = switch (direction)
				{
					case WEST -> new BlockPos(chunkPos.getStartX(), y, chunkPos.getStartZ() + i);
					case EAST -> new BlockPos(chunkPos.getEndX(), y, chunkPos.getStartZ() + i);
					case NORTH -> new BlockPos(chunkPos.getStartX() + i, y, chunkPos.getStartZ());
					case SOUTH -> new BlockPos(chunkPos.getStartX() + i, y, chunkPos.getEndZ());
					default -> null;
				};

				if (pos != null)
					addForcefieldVertex(buffer, matrixStack, client, pos, direction, textureOffset, 0.0f, 0.0f, camera);
			}
		}
	}

	private static void addForcefieldVertex(BufferBuilder buffer, MatrixStack matrixStack, MinecraftClient client, BlockPos pos, Direction direction, float textureOffset, float textureOffsetX, float textureOffsetY, Camera camera)
	{
		Vec3d cameraPos = camera.getPos();

	    matrixStack.push();
	    matrixStack.translate(pos.getX() - cameraPos.x, pos.getY() - cameraPos.y, pos.getZ() - cameraPos.z);
	    Matrix4f matrix = matrixStack.peek().getPositionMatrix();

		switch (direction)
		{
			case NORTH ->
			{
				addQuadVertices(buffer, matrix, 0, 0, -BORDER_FACE_OFFSET, 1, 0, -BORDER_FACE_OFFSET, 1, 1, -BORDER_FACE_OFFSET, 0, 1, -BORDER_FACE_OFFSET, -textureOffset, textureOffsetX, textureOffsetY, true);
				addQuadVertices(buffer, matrix, 0, 1, -BORDER_FACE_OFFSET, 1, 1, -BORDER_FACE_OFFSET, 1, 0, -BORDER_FACE_OFFSET, 0, 0, -BORDER_FACE_OFFSET, -textureOffset, textureOffsetX, textureOffsetY, true);
			}
			case SOUTH ->
			{
				addQuadVertices(buffer, matrix, 0, 0, 1 + BORDER_FACE_OFFSET, 1, 0, 1 + BORDER_FACE_OFFSET, 1, 1, 1 + BORDER_FACE_OFFSET, 0, 1, 1 + BORDER_FACE_OFFSET, textureOffset, textureOffsetX, textureOffsetY, false);
				addQuadVertices(buffer, matrix, 0, 1, 1 + BORDER_FACE_OFFSET, 1, 1, 1 + BORDER_FACE_OFFSET, 1, 0, 1 + BORDER_FACE_OFFSET, 0, 0, 1 + BORDER_FACE_OFFSET, textureOffset, textureOffsetX, textureOffsetY, false);
			}
			case WEST ->
			{
				addQuadVertices(buffer, matrix, -BORDER_FACE_OFFSET, 0, 0, -BORDER_FACE_OFFSET, 0, 1, -BORDER_FACE_OFFSET, 1, 1, -BORDER_FACE_OFFSET, 1, 0, textureOffset, textureOffsetX, textureOffsetY, false);
				addQuadVertices(buffer, matrix, -BORDER_FACE_OFFSET, 1, 0, -BORDER_FACE_OFFSET, 1, 1, -BORDER_FACE_OFFSET, 0, 1, -BORDER_FACE_OFFSET, 0, 0, textureOffset, textureOffsetX, textureOffsetY, false);
			}
			case EAST ->
			{
				addQuadVertices(buffer, matrix, 1 + BORDER_FACE_OFFSET, 0, 0, 1 + BORDER_FACE_OFFSET, 0, 1, 1 + BORDER_FACE_OFFSET, 1, 1, 1 + BORDER_FACE_OFFSET, 1, 0, -textureOffset, textureOffsetX, textureOffsetY, true);
				addQuadVertices(buffer, matrix, 1 + BORDER_FACE_OFFSET, 1, 0, 1 + BORDER_FACE_OFFSET, 1, 1, 1 + BORDER_FACE_OFFSET, 0, 1, 1 + BORDER_FACE_OFFSET, 0, 0, -textureOffset, textureOffsetX, textureOffsetY, true);
			}
			default ->
			{
				Frontier.LOGGER.error("TerritoryRenderer - quad direction not found!");
			}
		}

		matrixStack.pop();
	}

	@SuppressWarnings("unused")
	private static void addCornerVertex(BufferBuilder buffer, MatrixStack matrixStack, MinecraftClient client, BlockPos pos, boolean isMinX, boolean isMinZ, float textureOffset, float textureOffsetX, float textureOffsetY, Camera camera)
	{
        Direction direction = (isMinX ? (isMinZ ? Direction.NORTH : Direction.SOUTH) : (isMinZ ? Direction.NORTH : Direction.SOUTH));
        addForcefieldVertex(buffer, matrixStack, client, pos, direction, textureOffset, textureOffsetX, textureOffsetY, camera);
    }

	private static void addQuadVertices(BufferBuilder buffer, Matrix4f matrix, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4, float textureOffset, float textureOffsetX, float textureOffsetY, boolean flipTexture)
	{
		if (flipTexture)
		{
			buffer.vertex(matrix, x1, y1, z1).texture((textureOffsetX + 1 - textureOffset), (textureOffsetY + 1 - textureOffset));
			buffer.vertex(matrix, x2, y2, z2).texture((textureOffsetX + 0 - textureOffset), (textureOffsetY + 1 - textureOffset));
			buffer.vertex(matrix, x3, y3, z3).texture((textureOffsetX + 0 - textureOffset), (textureOffsetY + 0 - textureOffset));
			buffer.vertex(matrix, x4, y4, z4).texture((textureOffsetX + 1 - textureOffset), (textureOffsetY + 0 - textureOffset));
		}
		else
		{
			buffer.vertex(matrix, x1, y1, z1).texture((textureOffsetX + 0 + textureOffset), (textureOffsetY + 0 + textureOffset));
			buffer.vertex(matrix, x2, y2, z2).texture((textureOffsetX + 1 + textureOffset), (textureOffsetY + 0 + textureOffset));
			buffer.vertex(matrix, x3, y3, z3).texture((textureOffsetX + 1 + textureOffset), (textureOffsetY + 1 + textureOffset));
			buffer.vertex(matrix, x4, y4, z4).texture((textureOffsetX + 0 + textureOffset), (textureOffsetY + 1 + textureOffset));
		}
	}
	
	public static void drawForcefieldAtPosition(MinecraftClient client, MatrixStack matrixStack, BlockPos position, int sizeX, int sizeY, int sizeZ, Camera camera)
	{
		if (client.world == null)
			return;

	    int minX = position.getX();
	    int minY = position.getY();
	    int minZ = position.getZ();
	    int maxX = minX + sizeX;
	    int maxY = minY + sizeY;
	    int maxZ = minZ + sizeZ;

	    // set up rendering
	    RenderSystem.setShader(GameRenderer::getPositionTexProgram);
	    RenderSystem.setShaderTexture(0, FORCEFIELD_TEXTURE);
	    RenderSystem.enableBlend();
	    RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);
	    RenderSystem.enableDepthTest();
	    RenderSystem.depthMask(false);
	    RenderSystem.setShaderColor(convertRGB(R), convertRGB(G), convertRGB(B), A);

	    // disable face culling to render inside faces
	    RenderSystem.disableCull();

	    Tessellator tessellator = Tessellator.getInstance();
	    BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE);
	    long gameTime = client.world.getTime();
	    float textureOffset = (gameTime % 1000) / TEXTURE_SCROLL_SPEED;

	    // draw six faces of box
	    drawFace(buffer, matrixStack, minX, minY, minZ, maxX, maxY, maxZ, Direction.WEST, textureOffset, camera);
	    drawFace(buffer, matrixStack, minX, minY, minZ, maxX, maxY, maxZ, Direction.EAST, textureOffset, camera);
	    drawFace(buffer, matrixStack, minX, minY, minZ, maxX, maxY, maxZ, Direction.DOWN, textureOffset, camera);
	    drawFace(buffer, matrixStack, minX, minY, minZ, maxX, maxY, maxZ, Direction.UP, textureOffset, camera);
	    drawFace(buffer, matrixStack, minX, minY, minZ, maxX, maxY, maxZ, Direction.NORTH, textureOffset, camera);
	    drawFace(buffer, matrixStack, minX, minY, minZ, maxX, maxY, maxZ, Direction.SOUTH, textureOffset, camera);

	    BuiltBuffer builtBuffer = buffer.endNullable();
	    if (builtBuffer != null)
	    	BufferRenderer.drawWithGlobalProgram(builtBuffer);

	    // re-enable face culling after rendering
	    RenderSystem.enableCull();

	    RenderSystem.depthMask(true);
	    RenderSystem.disableBlend();
	    RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
	}


	private static void drawFace(BufferBuilder buffer, MatrixStack matrixStack, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, Direction direction, float textureOffset, Camera camera)
	{
	    Vec3d cameraPos = camera.getPos();

	    matrixStack.push();
	    matrixStack.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);
	    Matrix4f matrix = matrixStack.peek().getPositionMatrix();

	    addTiledFaceVertices(buffer, matrix, minX, minY, minZ, maxX, maxY, maxZ, direction, textureOffset);

	    matrixStack.pop();
	}

	private static void addTiledFaceVertices(BufferBuilder buffer, Matrix4f matrix, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, Direction direction, float textureOffset)
	{
		switch (direction)
		{
			case DOWN ->
			{
				float y = minY - BORDER_FACE_OFFSET;
				for (int x = minX; x < maxX; x++)
					for (int z = minZ; z < maxZ; z++)
						addQuadVertices(buffer, matrix, x, y, z + 1, x + 1, y, z + 1, x + 1, y, z, x, y, z, textureOffset, 0.0f, 0.0f, false);
			}
			case UP ->
			{
				float y = maxY + BORDER_FACE_OFFSET;
				for (int x = minX; x < maxX; x++)
					for (int z = minZ; z < maxZ; z++)
						addQuadVertices(buffer, matrix, x, y, z, x, y, z + 1, x + 1, y, z + 1, x + 1, y, z, textureOffset, 0.0f, 0.0f, false);
			}
			case NORTH ->
			{
				float z = minZ - BORDER_FACE_OFFSET;
				for (int x = minX; x < maxX; x++)
					for (int y = minY; y < maxY; y++)
						addQuadVertices(buffer, matrix, x, y, z, x, y + 1, z, x + 1, y + 1, z, x + 1, y, z, -textureOffset, 0.0f, 0.0f, true);
			}
			case SOUTH ->
			{
				float z = maxZ + BORDER_FACE_OFFSET;
				for (int x = minX; x < maxX; x++)
					for (int y = minY; y < maxY; y++)
						addQuadVertices(buffer, matrix, x + 1, y, z, x + 1, y + 1, z, x, y + 1, z, x, y, z, textureOffset, 0.0f, 0.0f, false);
			}
			case WEST ->
			{
				float x = minX - BORDER_FACE_OFFSET;
				for (int z = minZ; z < maxZ; z++)
					for (int y = minY; y < maxY; y++)
						addQuadVertices(buffer, matrix, x, y, z + 1, x, y + 1, z + 1, x, y + 1, z, x, y, z, textureOffset, 0.0f, 0.0f, false);
			}
			case EAST ->
			{
				float x = maxX + BORDER_FACE_OFFSET;
				for (int z = minZ; z < maxZ; z++)
					for (int y = minY; y < maxY; y++)
						addQuadVertices(buffer, matrix, x, y, z, x, y + 1, z, x, y + 1, z + 1, x, y, z + 1, -textureOffset, 0.0f, 0.0f, true);
			}
			default ->
			{
			}
		}
	}

	@SuppressWarnings("unused")
	private static Direction getDirection(int minX, int maxX, int minZ, int maxZ, int x, int z)
	{
		if (x == minX)
			return Direction.WEST;
		if (x == maxX)
			return Direction.EAST;
		if (z == minZ)
			return Direction.NORTH;
		if (z == maxZ)
			return Direction.SOUTH;
		return Direction.NORTH;
	}

	private static float convertRGB(float color)
	{
		return color / 255.0f;
	}
}
