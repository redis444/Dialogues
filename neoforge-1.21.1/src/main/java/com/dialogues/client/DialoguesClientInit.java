package com.dialogues.client;

import com.dialogues.DialoguesMod;
import com.rosegold.api.RoseGoldAPI;
import net.minecraft.client.Minecraft;
import java.util.UUID;

public final class DialoguesClientInit {
    private DialoguesClientInit() {}
    public static void init() {
        RoseGoldAPI.registerStageSimulator(DialoguesMod.MOD_ID, DialoguesSimulatorScreen::new);
        RoseGoldAPI.registerVoiceBridge(new RoseGoldAPI.VoiceBridge() {
            @Override public void onSelectOgg(String f) { CustomVoiceSoundManager.setSelectedCustomFile(f); }
            @Override public boolean playOgg(Minecraft m, UUID id, String f, float p, float v) {
                return CustomVoiceSoundManager.tryPlayCustomVoice(m, id, f, p, v);
            }
            @Override public void syncToServer() { ClientDialogueHandler.syncVoiceToServer(); }
        });
    }
}