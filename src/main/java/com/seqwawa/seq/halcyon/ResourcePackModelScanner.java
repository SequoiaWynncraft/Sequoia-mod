package com.seqwawa.seq.halcyon;

import net.minecraft.client.Minecraft;
import com.seqwawa.seq.utils.ResourcePackItemModelScanner;
import java.util.concurrent.CompletableFuture;

public final class ResourcePackModelScanner {
	private static CompletableFuture<ResourcePackItemModelScanner> scan;

	private ResourcePackModelScanner() {
	}

	public static void reset() {
		scan = null;
	}

	public static boolean isReady(Minecraft client) {
		if (scan == null) {
			var resources = client.getResourceManager();
			scan = CompletableFuture.supplyAsync(() -> {
				var scanner = new ResourcePackItemModelScanner();
				scanner.scan(resources);
				return scanner;
			});
		}
		return scan.isDone();
	}

	public static ModelInfo getModelInfo(String itemName, float model) {
		ResourcePackItemModelScanner scanner = scan.join();
		ResourcePackItemModelScanner.ModelInfo modelInfo = scanner.getModelInfo(itemName, model);
		if (modelInfo == null) return null;
		return new ModelInfo(modelInfo.threshold(), modelInfo.modelPath(), scanner.texture(modelInfo));
	}

	public static int normalizeAnimatedModel(float model) {
		return ResourcePackItemModelScanner.normalizeAnimatedModel(model);
	}

	public static boolean hasTexture(String itemName, int model, String texture) {
		return texture.equals(scan.join().getTextureForThreshold(itemName, model));
	}

	public record ModelInfo(int threshold, String modelPath, String texture) {
	}
}
