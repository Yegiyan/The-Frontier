package com.frontier.renderers;

import java.awt.Color;

import com.frontier.entities.settler.ArchitectEntity;
import com.frontier.entities.settler.FarmerEntity;
import com.frontier.entities.settler.LumberjackEntity;
import com.frontier.entities.settler.NomadEntity;
import com.frontier.entities.settler.SettlerEntity;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class SettlerEntityRenderer extends MobEntityRenderer<SettlerEntity, SettlerEntityModel> 
{
    private final SettlerEntityModel slim;
    private final SettlerEntityModel normal;
    
    private final MinecraftClient client = MinecraftClient.getInstance();
    private static final double SHOW_NAME_DISTANCE = 10D;
    private static final int GOAL_TEXT_COLOR = 0xBEB66D;
    private static final int LIGHT_RED = 0xFF7777;

    public SettlerEntityRenderer(EntityRendererFactory.Context context) 
    {
        super(context, new SettlerEntityModel(context.getPart(EntityModelLayers.PLAYER), false), 0.5F);
        normal = model;
        slim = new SettlerEntityModel(context.getPart(EntityModelLayers.PLAYER_SLIM), false);
        this.addFeature(new HeldItemFeatureRenderer<>(this, context.getHeldItemRenderer()));
    }
    
    @Override
    public void render(SettlerEntity entity, float yaw, float tickDelta, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light)
    {
        String gender = entity.getSettlerGender();
        model = gender.equals("Male") ? normal : slim;
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
  
        if (client.player == null)
        	return;

        double distance = client.player.distanceTo(entity);
        if (distance <= SHOW_NAME_DISTANCE)
        {
        	String alertText = getAlertText(entity);
        	int goalColor = alertText != null ? LIGHT_RED : GOAL_TEXT_COLOR;
        	renderText(Text.literal(alertText != null ? alertText : getGoalText(entity)), goalColor, 0.80D, entity, matrices, vertexConsumers, light);
        	renderText(entity.getName(), new Color(255, 255, 255, 255).getRGB(), 0.50D, entity, matrices, vertexConsumers, light);
        }
    }

    @Override
    public Identifier getTexture(SettlerEntity entity)
    {
        int index = entity.getSettlerTexture();
        String gender = entity.getSettlerGender();
        String profession = entity.getSettlerProfession();
        
        switch(profession)
        {
        	case "Nomad":
        		if (gender.equals("Male"))
                    return new Identifier("frontier", "textures/entity/nomad/nomad_male_" + index + ".png");
                else
                    return new Identifier("frontier", "textures/entity/nomad/nomad_female_" + index + ".png");
        	case "Architect":
        		if (gender.equals("Male"))
                    return new Identifier("frontier", "textures/entity/architect/architect_male_" + index + ".png");
                else
                    return new Identifier("frontier", "textures/entity/architect/architect_female_" + index + ".png");
        	case "Farmer":
        		if (gender.equals("Male"))
                    return new Identifier("frontier", "textures/entity/farmer/farmer_male_" + index + ".png");
                else
                    return new Identifier("frontier", "textures/entity/farmer/farmer_female_" + index + ".png");
        	case "Lumberjack":
        		if (gender.equals("Male"))
                    return new Identifier("frontier", "textures/entity/lumberjack/lumberjack_male_" + index + ".png");
                else
                    return new Identifier("frontier", "textures/entity/lumberjack/lumberjack_female_" + index + ".png");
        } 
        return null;
    }

    private String getGoalText(SettlerEntity entity)
    {
    	if (entity.isMovementPausedForInteraction())
    		return "Talking";

    	if (entity.getTarget() != null)
    		return "Defending Self";

    	if (entity instanceof ArchitectEntity architect)
    		return getArchitectGoalText(architect);

    	if (entity instanceof FarmerEntity farmer)
    		return getFarmerGoalText(farmer);

    	if (entity instanceof LumberjackEntity lumberjack)
    		return getLumberjackGoalText(lumberjack);

    	if (entity instanceof NomadEntity)
    		return isNight() ? "Leaving Settlement" : "Visiting Settlement";

    	if (entity.shouldIdleInHome())
    		return entity.getNavigation().isIdle() ? "Resting at Home" : "Going Home";

    	if (entity.shouldIdleInTownHall())
    		return entity.getNavigation().isIdle() ? "Waiting in Town Hall" : "Going to Town Hall";

    	return "Idle";
    }

    private String getAlertText(SettlerEntity entity)
    {
    	int alertCount = 0;
    	String firstAlert = null;

    	if (entity.needsClaimedBed())
    	{
    		alertCount++;
    		firstAlert = "Needs Housing";
    	}

    	if (entity instanceof ArchitectEntity architect && architect.needsMaterials())
    	{
    		alertCount++;
    		if (firstAlert == null)
    			firstAlert = "Needs Materials";
    	}

    	if (entity.needsFood())
    	{
    		alertCount++;
    		if (firstAlert == null)
    			firstAlert = "Needs Food";
    	}

		if (entity instanceof FarmerEntity farmer && farmer.needsUsableHoe())
		{
			alertCount++;
			if (firstAlert == null)
				firstAlert = "Needs Hoe";
		}

		if (entity instanceof LumberjackEntity lumberjack && lumberjack.needsUsableAxe())
		{
			alertCount++;
			if (firstAlert == null)
				firstAlert = "Needs Axe";
		}

    	if (alertCount == 0)
    		return null;

    	return alertCount == 1 ? firstAlert : "Requires Attention";
    }

    private String getArchitectGoalText(ArchitectEntity architect)
    {
    	return switch (architect.getState())
    	{
    		case IDLE -> "Idle";
    		case GOING_TO_BUILD_SITE -> "Going to Build Site";
    		case GOING_TO_TOWNHALL -> "Going to Town Hall";
    		case IDLE_IN_TOWNHALL -> "Waiting in Town Hall";
    		case GATHER_MATERIALS -> "Gathering Materials";
    		case BUILD_STRUCTURE -> "Constructing";
    		case REPAIR_STRUCTURE -> "Repairing";
    		case UPGRADE_STRUCTURE -> "Upgrading";
    	};
    }

    private String getFarmerGoalText(FarmerEntity farmer)
    {
    	return switch (farmer.getState())
    	{
    		case IDLE -> "Idle";
    		case IDLE_IN_HOME -> "Resting at Home";
    		case GOING_HOME -> "Going Home";
    		case GOING_TO_TOWNHALL -> "Going to Town Hall";
    		case IDLE_IN_TOWNHALL -> "Waiting in Town Hall";
    		case GATHER_TOOLS -> "Gathering Tools";
    		case GATHER_SEEDS -> "Gathering Seeds";
    		case GOING_TO_FARM -> "Going to Farm";
    		case TILL_SOIL -> "Tilling Soil";
    		case PLANT_CROPS -> "Planting Crops";
    		case HARVEST_CROPS -> "Harvesting Crops";
    		case DEPOSIT_CROPS -> "Depositing Crops";
    		case INSPECT_CROPS -> "Inspecting Crops";
    	};
    }

    private String getLumberjackGoalText(LumberjackEntity lumberjack)
    {
    	return switch (lumberjack.getState())
    	{
    		case IDLE -> "Idle";
    		case IDLE_IN_HOME -> "Resting at Home";
    		case GOING_HOME -> "Going Home";
    		case GOING_TO_TOWNHALL -> "Going to Town Hall";
    		case IDLE_IN_TOWNHALL -> "Waiting in Town Hall";
    		case GATHER_TOOLS -> "Gathering Tools";
    		case SEARCHING_TREES -> "Searching for Trees";
    		case CUTTING_TREE -> "Cutting Tree";
    		case TENDING_SAPLINGS -> "Tending to Saplings";
    		case DEPOSIT_LOGS -> "Depositing Resources";
    	};
    }

    private boolean isNight()
    {
    	return client.world != null && !client.world.isDay();
    }
    
    private void renderText(Text text, int textColor, double height, SettlerEntity entity, MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light)
    {
    	if (MinecraftClient.getInstance().options.hudHidden)
            return;

        int textHighlightOpacity = new Color(0, 0, 0, 60).getRGB();

        matrices.push();
        matrices.translate(0.0D, entity.getHeight() + height, 0.0D);
        matrices.multiply(MinecraftClient.getInstance().gameRenderer.getCamera().getRotation());
        matrices.scale(-0.025F, -0.025F, 0.025F);

        TextRenderer textRenderer = this.getTextRenderer();
        float width = (float) (-textRenderer.getWidth(text) / 2);
        textRenderer.draw(text, width, 0, textColor, false, matrices.peek().getPositionMatrix(), vertexConsumers, TextRenderer.TextLayerType.NORMAL, textHighlightOpacity, light);

        matrices.pop();
    }
}
