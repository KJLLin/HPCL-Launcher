/*
 * Hello Minecraft! Launcher
 * Copyright (C) 2021  huangyuhui <huanghongxun2008@126.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.jackhuang.hmcl.game;

import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.beans.binding.ObjectBinding;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.auth.Account;
import org.jackhuang.hmcl.auth.ServerResponseMalformedException;
import org.jackhuang.hmcl.auth.microsoft.MicrosoftAccount;
import org.jackhuang.hmcl.auth.offline.OfflineAccount;
import org.jackhuang.hmcl.auth.offline.Skin;
import org.jackhuang.hmcl.auth.yggdrasil.*;
import org.jackhuang.hmcl.setting.DownloadProviders;
import org.jackhuang.hmcl.task.FileDownloadTask;
import org.jackhuang.hmcl.task.Schedulers;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.util.Holder;
import org.jackhuang.hmcl.util.StringUtils;
import org.jackhuang.hmcl.util.javafx.BindingMapping;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static java.util.Collections.emptyMap;
import static java.util.Collections.singletonMap;
import static java.util.Objects.requireNonNull;
import static org.jackhuang.hmcl.util.Lang.threadPool;
import static org.jackhuang.hmcl.util.logging.Logger.LOG;

/**
 * @author yushijinhun
 */
@NotNullByDefault
public final class TexturesLoader {

    private TexturesLoader() {
    }

    // ==== Texture Loading ====
    @NotNullByDefault
    public record LoadedTexture(Image image, Map<String, String> metadata) {
        public LoadedTexture {
            requireNonNull(image);
            requireNonNull(metadata);
        }
    }

    private static final ThreadPoolExecutor POOL = threadPool("TexturesDownload", true, 2, 10, TimeUnit.SECONDS);
    private static final Path TEXTURES_DIR = Metadata.HMCL_USER_HOME.resolve("skins");

    private static Path getTexturePath(Texture texture) {
        String url = texture.url();
        int slash = url.lastIndexOf('/');
        int dot = url.lastIndexOf('.');
        if (dot < slash) {
            dot = url.length();
        }
        String hash = url.substring(slash + 1, dot);
        String prefix = hash.length() > 2 ? hash.substring(0, 2) : "xx";
        return TEXTURES_DIR.resolve(prefix).resolve(hash);
    }

    public static LoadedTexture loadTexture(Texture texture) throws Throwable {
        if (StringUtils.isBlank(texture.url())) {
            throw new IOException("Texture url is empty");
        }

        Path file = getTexturePath(texture);
        if (!Files.isRegularFile(file)) {
            // download it
            try {
                new FileDownloadTask(DownloadProviders.getDownloadProvider().getDownloadCandidates(texture.url()), file).run();
                LOG.info("Texture downloaded: " + texture.url());
            } catch (Exception e) {
                if (Files.isRegularFile(file)) {
                    // concurrency conflict?
                    LOG.warning("Failed to download texture " + texture.url() + ", but the file is available", e);
                } else {
                    throw new IOException("Failed to download texture " + texture.url());
                }
            }
        }

        Image img;
        try (InputStream in = Files.newInputStream(file)) {
            img = new Image(in);
        }

        if (img.isError())
            throw img.getException();

        Map<String, String> metadata = texture.metadata();
        if (metadata == null) {
            metadata = emptyMap();
        }
        return new LoadedTexture(img, metadata);
    }
    // ====

    // ==== Skins ====
    private static final String[] DEFAULT_SKINS = {"alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri"};

    public static Image getDefaultSkinImage() {
        return FXUtils.newBuiltinImage("/assets/img/skin/wide/steve.png");
    }

    public static LoadedTexture getDefaultSkin(UUID uuid) {
        int idx = Math.floorMod(uuid.hashCode(), DEFAULT_SKINS.length * 2);
        TextureModel model;
        Image skin;
        if (idx < DEFAULT_SKINS.length) {
            model = TextureModel.SLIM;
            skin = FXUtils.newBuiltinImage("/assets/img/skin/slim/" + DEFAULT_SKINS[idx] + ".png");
        } else {
            model = TextureModel.WIDE;
            skin = FXUtils.newBuiltinImage("/assets/img/skin/wide/" + DEFAULT_SKINS[idx - DEFAULT_SKINS.length] + ".png");
        }

        return new LoadedTexture(skin, singletonMap("model", model.modelName));
    }

    public static TextureModel getDefaultModel(UUID uuid) {
        return TextureModel.WIDE.modelName.equals(getDefaultSkin(uuid).metadata().get("model"))
                ? TextureModel.WIDE
                : TextureModel.SLIM;
    }

    /// Only public content-addressed skins qualify. Never retain a URL, profile or session.
    private static final Pattern PUBLIC_SKIN = Pattern.compile("https?://textures[.]minecraft[.]net/texture/([a-f0-9]{32,64})");
    /// A maximum of 64 small decoded images (about 1 MiB of pixels).
    private static final LinkedHashMap<String, Image> AVATAR_SKINS = new LinkedHashMap<>(64, 0.75f, true);

    /// Resolve cache hits immediately to avoid briefly displaying the default avatar on rebind.
    /// Profile refresh still resolves the current texture. A different hash is a cache miss.
    private static CompletableFuture<LoadedTexture> loadAvatarSkin(@Nullable Texture texture, LoadedTexture fallback) {
        if (texture == null || StringUtils.isBlank(texture.url()))
            return CompletableFuture.completedFuture(fallback);

        var match = PUBLIC_SKIN.matcher(texture.url());
        @Nullable String hash = match.matches() ? match.group(1) : null;
        if (hash != null) {
            synchronized (AVATAR_SKINS) {
                @Nullable Image cached = AVATAR_SKINS.get(hash);
                if (cached != null) {
                    var metadata = texture.metadata();
                    return CompletableFuture.completedFuture(new LoadedTexture(cached, metadata == null ? emptyMap() : metadata));
                }
            }
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                LoadedTexture loaded = loadTexture(texture);
                Image skin = loaded.image();
                if (hash != null && skin.getWidth() == 64 && (skin.getHeight() == 32 || skin.getHeight() == 64)) {
                    synchronized (AVATAR_SKINS) {
                        AVATAR_SKINS.put(hash, skin);
                        if (AVATAR_SKINS.size() > 64)
                            AVATAR_SKINS.remove(AVATAR_SKINS.keySet().iterator().next());
                    }
                }
                return loaded;
            } catch (Throwable e) {
                LOG.warning("Failed to load skin, using fallback texture", e);
                return fallback;
            }
        }, POOL);
    }

    public static ObjectBinding<LoadedTexture> skinBinding(YggdrasilService service, UUID uuid) {
        LoadedTexture uuidFallback = getDefaultSkin(uuid);
        return BindingMapping.of(service.getProfileRepository().binding(uuid))
                .map(profile -> profile
                        .flatMap(it -> {
                            try {
                                return YggdrasilService.getTextures(it);
                            } catch (ServerResponseMalformedException e) {
                                LOG.warning("Failed to parse texture payload", e);
                                return Optional.empty();
                            }
                        })
                        .flatMap(it -> Optional.ofNullable(it.get(TextureType.SKIN)))
                        .filter(it -> StringUtils.isNotBlank(it.url())))
                .asyncMap(it -> loadAvatarSkin(it.orElse(null), uuidFallback), uuidFallback);
    }

    /// Persist only a reference to a successfully decoded public skin.
    private static final MicrosoftSkinCache MICROSOFT_SKINS = new MicrosoftSkinCache(TEXTURES_DIR);

    /// Read on the texture pool; never request a profile or texture from the network here.
    private static LoadedTexture restoreAvatar(UUID id, LoadedTexture fallback) {
        @Nullable Path file = MICROSOFT_SKINS.find(id);
        if (file != null) {
            try (InputStream stream = Files.newInputStream(file)) {
                Image image = new Image(stream);
                if (!image.isError() && image.getWidth() == 64 && (image.getHeight() == 32 || image.getHeight() == 64))
                    return new LoadedTexture(image, emptyMap());
            } catch (IOException e) {
                LOG.warning("Could not restore Microsoft avatar", e);
            }
        }
        return fallback;
    }

    /// Share a live request across the header, account list and switcher without retaining accounts.
    private static final Map<MicrosoftAccount, WeakReference<MicrosoftAvatar>> AVATARS = new WeakHashMap<>();

    /// Only accessed by the JavaFX thread.
    private static MicrosoftAvatar microsoftAvatar(MicrosoftAccount account, LoadedTexture fallback) {
        var ref = AVATARS.get(account);
        @Nullable MicrosoftAvatar avatar = ref == null ? null : ref.get();
        if (avatar == null) {
            avatar = new MicrosoftAvatar(account.getProfileID(), account.getTextures(), fallback);
            AVATARS.put(account, new WeakReference<>(avatar));
        }
        return avatar;
    }

    /// Keep local restoration independent of the profile request and reject late completions.
    @NotNullByDefault
    private static final class MicrosoftAvatar extends SimpleObjectProperty<LoadedTexture> {
        /// Keep the profile binding alive as long as a view displays this account.
        private final ObservableValue<Optional<Map<TextureType, Texture>>> profiles;
        /// The last applied online result takes priority over disk restoration.
        private boolean resolved;
        /// Invalidate outstanding downloads when the profile changes.
        private long revision;
        /// Serialize index writes in the order in which skins are applied.
        private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);

        /// Restore the previous skin even if the new profile request never completes.
        MicrosoftAvatar(UUID id, ObservableValue<Optional<Map<TextureType, Texture>>> profiles, LoadedTexture fallback) {
            super(fallback);
            this.profiles = profiles;
            CompletableFuture.supplyAsync(() -> restoreAvatar(id, fallback), POOL)
                    .thenAcceptAsync(image -> {
                        if (!resolved) set(image);
                    }, Schedulers.javafx());
            profiles.addListener((obs, old, value) -> refresh(id, fallback));
            refresh(id, fallback);
        }

        /// Missing profile data means pending or offline. An explicit empty skin means reset.
        private void refresh(UUID id, LoadedTexture fallback) {
            long request = ++revision;
            var profile = profiles.getValue();
            if (profile.isEmpty()) return;
            @Nullable Texture texture = profile.get().get(TextureType.SKIN);
            if (texture == null) {
                applySkin(id, fallback, null);
                return;
            }
            @Nullable String url = texture.url();
            if (url == null) return;
            var match = PUBLIC_SKIN.matcher(url);
            @Nullable String hash = match.matches() ? match.group(1) : null;
            loadAvatarSkin(texture, fallback).thenAcceptAsync(result -> {
                if (request == revision && result != fallback)
                    applySkin(id, result, hash);
            }, Schedulers.javafx());
        }

        /// Only successful profile results may replace the offline fallback.
        private void applySkin(UUID id, LoadedTexture skin, @Nullable String hash) {
            resolved = true;
            writes = writes.thenRunAsync(() -> MICROSOFT_SKINS.update(id, hash), POOL);
            set(skin);
        }
    }

    public static ObservableValue<LoadedTexture> skinBinding(Account account) {
        LoadedTexture uuidFallback = getDefaultSkin(account.getProfileID());
        if (account instanceof MicrosoftAccount microsoft) {
            return microsoftAvatar(microsoft, uuidFallback);
        } else if (account instanceof OfflineAccount) {
            OfflineAccount offlineAccount = (OfflineAccount) account;

            SimpleObjectProperty<LoadedTexture> binding = new SimpleObjectProperty<>();
            InvalidationListener listener = o -> {
                Skin skin = offlineAccount.getSkin();
                String profileName = offlineAccount.getProfileName();

                binding.set(uuidFallback);
                if (skin != null) {
                    skin.load(profileName).setExecutor(POOL).whenComplete(Schedulers.javafx(), (result, exception) -> {
                        if (exception != null) {
                            LOG.warning("Failed to load texture", exception);
                        } else if (result != null && result.skin() != null && result.skin().image() != null) {
                            Map<String, String> metadata;
                            if (result.model() != null) {
                                metadata = singletonMap("model", result.model().modelName);
                            } else {
                                metadata = emptyMap();
                            }

                            binding.set(new LoadedTexture(result.skin().image(), metadata));
                        }
                    }).start();
                }
            };

            listener.invalidated(offlineAccount);

            binding.addListener(new Holder<>(listener));
            offlineAccount.addListener(new WeakInvalidationListener(listener));

            return binding;
        } else {
            return BindingMapping.of(account.getTextures())
                    .asyncMap(textures -> loadAvatarSkin(
                            textures.map(map -> map.get(TextureType.SKIN)).orElse(null), uuidFallback), uuidFallback);
        }
    }

    // ====

    // ==== Avatar ====
    public static void drawAvatar(Canvas canvas, Image skin) {
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, canvas.getWidth(), canvas.getHeight());

        int size = (int) canvas.getWidth();
        int scale = (int) skin.getWidth() / 64;
        int faceOffset = (int) Math.round(size / 18.0);

        g.setImageSmoothing(false);
        drawAvatar(g, skin, size, scale, faceOffset);
    }

    private static void drawAvatar(GraphicsContext g, Image skin, int size, int scale, int faceOffset) {
        g.drawImage(skin,
                8 * scale, 8 * scale, 8 * scale, 8 * scale,
                faceOffset, faceOffset, size - 2 * faceOffset, size - 2 * faceOffset);
        g.drawImage(skin,
                40 * scale, 8 * scale, 8 * scale, 8 * scale,
                0, 0, size, size);
    }

    @NotNullByDefault
    private static final class SkinBindingChangeListener implements ChangeListener<LoadedTexture> {
        static final WeakHashMap<Canvas, SkinBindingChangeListener> hole = new WeakHashMap<>();

        final WeakReference<Canvas> canvasRef;
        final ObservableValue<LoadedTexture> binding;

        SkinBindingChangeListener(Canvas canvas, ObservableValue<LoadedTexture> binding) {
            this.canvasRef = new WeakReference<>(canvas);
            this.binding = binding;
        }

        @Override
        public void changed(ObservableValue<? extends LoadedTexture> observable,
                            @Nullable LoadedTexture oldValue, LoadedTexture loadedTexture) {
            Canvas canvas = canvasRef.get();
            if (canvas != null)
                drawAvatar(canvas, loadedTexture.image);
        }
    }

    public static void fxAvatarBinding(Canvas canvas, ObservableValue<LoadedTexture> skinBinding) {
        synchronized (SkinBindingChangeListener.hole) {
            SkinBindingChangeListener oldListener = SkinBindingChangeListener.hole.remove(canvas);
            if (oldListener != null)
                oldListener.binding.removeListener(oldListener);

            SkinBindingChangeListener listener = new SkinBindingChangeListener(canvas, skinBinding);
            listener.changed(skinBinding, null, skinBinding.getValue());
            skinBinding.addListener(listener);

            SkinBindingChangeListener.hole.put(canvas, listener);
        }
    }

    public static void bindAvatar(Canvas canvas, YggdrasilService service, UUID uuid) {
        fxAvatarBinding(canvas, skinBinding(service, uuid));
    }

    public static void bindAvatar(Canvas canvas, Account account) {
        if (account instanceof YggdrasilAccount || account instanceof MicrosoftAccount || account instanceof OfflineAccount)
            fxAvatarBinding(canvas, skinBinding(account));
        else {
            unbindAvatar(canvas);
            drawAvatar(canvas, getDefaultSkin(account.getProfileID()).image);
        }
    }

    public static void unbindAvatar(Canvas canvas) {
        synchronized (SkinBindingChangeListener.hole) {
            SkinBindingChangeListener oldListener = SkinBindingChangeListener.hole.remove(canvas);
            if (oldListener != null)
                oldListener.binding.removeListener(oldListener);
        }
    }
    // ====
}
