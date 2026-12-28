package mimic;

import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.AudioPlayer;
import de.maxhenkel.voicechat.api.audiochannel.EntityAudioChannel;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Audio of players who typed /mimic voice on. Sent only to the program on this PC. */
public class VoiceMemory {
    static volatile VoicechatServerApi api;
    private static final String URL = "http://127.0.0.1:5055";
    private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(3)).build();
    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

    private static class State {
        OpusDecoder decoder;
        final ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        long lastPacket;
    }

    static void allow(UUID id) { STATES.computeIfAbsent(id, k -> new State()); }

    static void forget(UUID id) {
        State s = STATES.remove(id);
        if (s == null) return;
        synchronized (s) {
            if (s.decoder != null) s.decoder.close();
            s.decoder = null;
        }
        HTTP.sendAsync(request("/forget", id).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.discarding());
    }

    static void onMicrophone(UUID id, byte[] opus) {
        State s = STATES.get(id);
        if (s == null || api == null || opus.length == 0) return;
        synchronized (s) {
            if (STATES.get(id) != s) return;
            if (s.decoder == null) s.decoder = api.createDecoder();
            short[] samples = s.decoder.decode(opus);
            if (s.pcm.size() < 48000 * 2 * 12) {   // 12 seconds max
                ByteBuffer b = ByteBuffer.allocate(samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
                b.asShortBuffer().put(samples);
                s.pcm.writeBytes(b.array());
            }
            s.lastPacket = System.currentTimeMillis();
        }
    }

    /** Every tick: whoever finished a sentence gets an answer, or the mod just learns their voice. */
    static void tick(MinecraftServer server) {
        if (api == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            State s = STATES.get(p.getUUID());
            if (s == null) continue;
            byte[] said;
            synchronized (s) {
                if (s.pcm.size() <= 48000 || System.currentTimeMillis() - s.lastPacket < 800) continue;
                said = s.pcm.toByteArray();
                s.pcm.reset();
            }
            MimicEntity mimic = p.serverLevel().getEntitiesOfClass(MimicEntity.class, p.getBoundingBox().inflate(24),
                            m -> m.isAlive() && free(m) && m.getTargetPlayer() != null)
                    .stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(p))).orElse(null);
            if (mimic != null) talk(server, mimic, p.getUUID(), said);
            else HTTP.sendAsync(request("/learn", p.getUUID()).POST(HttpRequest.BodyPublishers.ofByteArray(said)).build(),
                    HttpResponse.BodyHandlers.discarding());
        }
    }

    /** Starts talking by itself after 40 quiet seconds. */
    static void idle(MimicEntity mimic) {
        if (api != null && free(mimic) && System.currentTimeMillis() - mimic.lastSpoke > 40000)
            talk(mimic.getServer(), mimic, mimic.getTargetPlayer(), new byte[0]);
    }

    private static boolean free(MimicEntity m) {
        return !m.busy && (m.voice == null || !m.voice.isPlaying());
    }

    private static void talk(MinecraftServer server, MimicEntity mimic, UUID speaker, byte[] said) {
        UUID copy = mimic.getTargetPlayer();
        mimic.busy = true;
        mimic.lastSpoke = System.currentTimeMillis();
        HttpRequest req = request("/talk", speaker).header("X-Mimic-Copy", copy.toString())
                .timeout(Duration.ofSeconds(120)).POST(HttpRequest.BodyPublishers.ofByteArray(said)).build();
        HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofByteArray()).whenComplete((res, err) -> server.execute(() -> {
            mimic.busy = false;
            mimic.lastSpoke = System.currentTimeMillis();
            if (err != null) { System.out.println("[mimic] Voice server not reachable: " + err); return; }
            // Only use a voice whose owner still has voice on
            if (res.statusCode() == 200 && mimic.isAlive() && STATES.containsKey(copy)) speak(mimic, res.body());
        }));
    }

    private static HttpRequest.Builder request(String path, UUID player) {
        return HttpRequest.newBuilder(URI.create(URL + path)).header("X-Mimic-Player", player.toString());
    }

    private static void speak(MimicEntity mimic, byte[] pcm) {
        short[] audio = new short[pcm.length / 2];
        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(audio);
        EntityAudioChannel channel = api.createEntityAudioChannel(UUID.randomUUID(), api.fromEntity(mimic));
        if (channel == null) return;
        channel.setDistance(32);
        mimic.voice = api.createAudioPlayer(channel, api.createEncoder(), audio);
        mimic.voice.startPlaying();
    }
}
