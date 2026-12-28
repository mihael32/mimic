package mimic;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.*;

public class MimicVoice implements VoicechatPlugin {
    @Override public String getPluginId() { return "mimic"; }

    @Override
    public void registerEvents(EventRegistration events) {
        events.registerEvent(VoicechatServerStartedEvent.class, e -> VoiceMemory.api = e.getVoicechat());
        events.registerEvent(MicrophonePacketEvent.class, e -> {
            if (e.getSenderConnection() == null) return;
            VoiceMemory.onMicrophone(e.getSenderConnection().getPlayer().getUuid(), e.getPacket().getOpusEncodedData());
        });
    }
}
