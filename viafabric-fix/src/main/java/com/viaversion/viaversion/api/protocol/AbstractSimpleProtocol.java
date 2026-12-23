package com.viaversion.viaversion.api.protocol;

/**
 * ViaVersion 5.9 moved this class, but the last ViaFabric builds for Minecraft 1.21 to 1.21.10 still look for it
 * here and stop the server. Newer clients, Horizon's included, need a ViaVersion newer than that.
 */
public abstract class AbstractSimpleProtocol extends com.viaversion.viaversion.protocol.AbstractSimpleProtocol {}
