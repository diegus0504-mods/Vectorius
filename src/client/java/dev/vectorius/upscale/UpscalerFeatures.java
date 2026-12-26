/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.renderpearl.api.device.BackendCreationException;
import com.mojang.renderpearl.backend.vulkan.VulkanFeatureSets;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.mojang.renderpearl.backend.vulkan.init.VulkanFeature;
import com.mojang.renderpearl.backend.vulkan.init.VulkanPNextStruct;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceAntiLagFeaturesAMD;
import org.lwjgl.vulkan.VkPhysicalDeviceComputeShaderDerivativesFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceCooperativeMatrixFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceCooperativeMatrixMaintenance1FeaturesEXT;
import org.lwjgl.vulkan.VkPhysicalDeviceMaintenance4Features;
import org.lwjgl.vulkan.VkPhysicalDeviceMutableDescriptorTypeFeaturesEXT;
import org.lwjgl.vulkan.VkPhysicalDevicePresentIdFeaturesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceShaderFloat8FeaturesEXT;
import org.lwjgl.vulkan.VkPhysicalDeviceShaderIntegerDotProductFeatures;
import org.lwjgl.vulkan.VkPhysicalDeviceSubgroupSizeControlFeatures;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** What the libraries of FSR, XeSS and DLSS, and Anti-Lag 2 and Reflex, need the Vulkan device to be created with. Each thing only if the card has it. */
public final class UpscalerFeatures {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	private static final String MUTABLE_DESCRIPTORS = "VK_EXT_mutable_descriptor_type";
	private static final Set<String> SHARED_WITH_DIRECTX = Set.of("VK_KHR_external_memory_win32", "VK_KHR_external_semaphore_win32");
	private static final String FLOAT8 = "VK_EXT_shader_float8";
	private static final int NVIDIA = 0x10DE;

	private static boolean fastFsr4;
	private static boolean xess;
	private static boolean directX;
	private static boolean nvidia;
	private static boolean dlss;
	private static boolean dlssFrames;
	/** What NVIDIA says the card or its driver cannot do. */
	private static final Set<OfficialLibrary> IMPOSSIBLE = EnumSet.noneOf(OfficialLibrary.class);

	private UpscalerFeatures() {
	}

	/**
	 * Whether FSR 4 is as quick as it is meant to be, which takes numbers of 8 bits with decimals: the RX 9000 have them. The
	 * RX 7000 and 6000 can do it with whole numbers, but it takes several times longer.
	 */
	static boolean hasFastFsr4() {
		return fastFsr4;
	}

	/** Whether the device of the game was created with what it needs. */
	static boolean hasXess() {
		return xess;
	}

	/** Whether DirectX can use what Vulkan draws. */
	static boolean hasDirectX() {
		return directX;
	}

	static boolean hasDlss() {
		return dlss;
	}

	public static boolean hasDlssFrames() {
		return dlssFrames;
	}

	/** Whether it could have been, with that file of NVIDIA in place when the game started. */
	static boolean couldDlss(OfficialLibrary what) {
		return nvidia && Dlss.hasBridge() && !IMPOSSIBLE.contains(what);
	}

	public static FeatureSet supportedBy(VkPhysicalDevice device) throws BackendCreationException {
		Set<String> available = VulkanUtils.enumerateExtensions(device);
		Set<String> extensions = new HashSet<>();
		Set<VulkanFeature> features = new HashSet<>();
		for (FeatureSet wanted : wanted()) {
			if (available.containsAll(wanted.extensions())) {
				Set<VulkanFeature> supported = wanted.supportedFeatures(device);
				if (!supported.isEmpty() || wanted.features().isEmpty()) {
					extensions.addAll(wanted.extensions());
					features.addAll(supported);
				}
			}
		}
		fastFsr4 = extensions.contains(FLOAT8);
		xess = extensions.contains(MUTABLE_DESCRIPTORS);
		directX = extensions.containsAll(SHARED_WITH_DIRECTX);
		nvidia = isOfNvidia(device);
		dlss = addDlss(OfficialLibrary.DLSS, device, available, extensions);
		dlssFrames = addDlss(OfficialLibrary.DLSS_FRAMES, device, available, extensions);
		return new FeatureSet("Vectorius", extensions, features);
	}

	private static boolean isOfNvidia(VkPhysicalDevice device) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.malloc(stack);
			VK10.vkGetPhysicalDeviceProperties(device, properties);
			return properties.vendorID() == NVIDIA;
		}
	}

	/** The library itself knows which extensions, and is only asked on cards of NVIDIA. */
	private static boolean addDlss(OfficialLibrary what, VkPhysicalDevice device, Set<String> available, Set<String> extensions) {
		if (!couldDlss(what) || !what.isReady()) {
			return false;
		}
		try {
			int obstacles = Dlss.obstacles(device, what);
			if (obstacles != 0) {
				LOG.info("NVIDIA says this system cannot use {}: {}", what.file(), Integer.toBinaryString(obstacles));
				IMPOSSIBLE.add(what);
				return false;
			}
			Set<String> needed = Dlss.extensions(device, what);
			// The old form of what is a feature of Vulkan 1.2, and both at once are not allowed.
			needed.remove("VK_EXT_buffer_device_address");
			if (!available.containsAll(needed)) {
				LOG.info("The driver lacks something {} needs: {}", what.file(), needed);
				IMPOSSIBLE.add(what);
				return false;
			}
			extensions.addAll(needed);
			// Those there have been so far are part of Vulkan 1.1.
			LOG.info("{} asks the instance for {} and the device for {}", what.file(), Dlss.instanceExtensions(what), needed);
			return true;
		} catch (IOException | LinkageError | RuntimeException e) {
			LOG.warn("{} is not available", what.file(), e);
			return false;
		}
	}

	private static List<FeatureSet> wanted() {
		VulkanPNextStruct vulkan10 = VulkanFeatureSets.VK10_FEATURES_STRUCT;
		VulkanPNextStruct vulkan11 = VulkanFeatureSets.VK11_FEATURES_STRUCT;
		VulkanPNextStruct vulkan12 = VulkanFeatureSets.VK12_FEATURES_STRUCT;
		return List.of(
			features(vulkan10, Set.of(), "shaderInt16", "shaderInt64", "shaderStorageImageWriteWithoutFormat"),
			features(vulkan11, Set.of(), "storageBuffer16BitAccess", "uniformAndStorageBuffer16BitAccess", "variablePointersStorageBuffer", "variablePointers"),
			features(vulkan12, Set.of(), "shaderFloat16", "shaderInt8", "storageBuffer8BitAccess", "uniformAndStorageBuffer8BitAccess",
				"shaderSubgroupExtendedTypes", "descriptorBindingPartiallyBound", "shaderStorageBufferArrayNonUniformIndexing",
				"vulkanMemoryModel", "vulkanMemoryModelDeviceScope", "bufferDeviceAddress", "uniformBufferStandardLayout"),
			features(new VulkanPNextStruct(VkPhysicalDeviceSubgroupSizeControlFeatures.class), Set.of("VK_EXT_subgroup_size_control"),
				"subgroupSizeControl", "computeFullSubgroups"),
			features(new VulkanPNextStruct(VkPhysicalDeviceShaderIntegerDotProductFeatures.class), Set.of("VK_KHR_shader_integer_dot_product"),
				"shaderIntegerDotProduct"),
			features(new VulkanPNextStruct(VkPhysicalDeviceMaintenance4Features.class), Set.of("VK_KHR_maintenance4"), "maintenance4"),
			features(new VulkanPNextStruct(VkPhysicalDeviceCooperativeMatrixFeaturesKHR.class), Set.of("VK_KHR_cooperative_matrix"), "cooperativeMatrix"),
			features(new VulkanPNextStruct(VkPhysicalDeviceShaderFloat8FeaturesEXT.class), Set.of(FLOAT8, "VK_KHR_cooperative_matrix"),
				"shaderFloat8", "shaderFloat8CooperativeMatrix"),
			// FSR 4 asks for the older one of NVIDIA, which became this.
			features(new VulkanPNextStruct(VkPhysicalDeviceCooperativeMatrixMaintenance1FeaturesEXT.class), Set.of("VK_EXT_cooperative_matrix_maintenance1", "VK_KHR_cooperative_matrix"),
				"cooperativeMatrixConversions"),
			// The FSR 4 of cards older than the RX 9000, with whole numbers, samples in its first step as if it were drawing.
			features(new VulkanPNextStruct(VkPhysicalDeviceComputeShaderDerivativesFeaturesKHR.class), Set.of("VK_KHR_compute_shader_derivatives"),
				"computeDerivativeGroupLinear", "computeDerivativeGroupQuads"),
			features(new VulkanPNextStruct(VkPhysicalDeviceMutableDescriptorTypeFeaturesEXT.class), Set.of(MUTABLE_DESCRIPTORS), "mutableDescriptorType"),
			features(vulkan12, SHARED_WITH_DIRECTX),
			features(new VulkanPNextStruct(VkPhysicalDeviceAntiLagFeaturesAMD.class), Set.of("VK_AMD_anti_lag"), "antiLag"),
			features(new VulkanPNextStruct(VkPhysicalDevicePresentIdFeaturesKHR.class), Set.of("VK_NV_low_latency2", "VK_KHR_present_id"), "presentId"));
	}

	private static FeatureSet features(VulkanPNextStruct struct, Set<String> extensions, String... names) {
		Set<VulkanFeature> features = new HashSet<>();
		for (String name : names) {
			features.add(new VulkanFeature(struct, name));
		}
		return new FeatureSet("Vectorius " + struct, extensions, features);
	}
}
