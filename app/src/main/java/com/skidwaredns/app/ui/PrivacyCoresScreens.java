package com.skidwaredns.app.ui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.skidwaredns.app.config.SkidConfig;
import com.skidwaredns.app.net.I2pCore;
import com.skidwaredns.app.net.TorCore;
import com.skidwaredns.app.util.SkidEventBus;
import com.skidwaredns.app.vpn.SkidVpnService;
import com.skidwaredns.app.vpn.TunNatEngine;

/**
 * Live Tor / I2P / VPN cores. Talks to Orbot and i2pd on the phone;
 * userspace NAT is inside this APK. No bundled Tor/i2pd binary.
 */
public final class PrivacyCoresScreens {

    public static final int SUB_CORES = 48;

    private PrivacyCoresScreens() {}

    public static View build(final Context ctx, final ConfigureScreens.HostCallbacks host) {
        ScrollView sv = new ScrollView(ctx);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = UiFactory.dp(ctx, 14);
        col.setPadding(pad, pad, pad, UiFactory.dp(ctx, 28));

        final SkidConfig cfg = host.getConfig();
        col.addView(UiFactory.backHeader(ctx, "Privacy cores",
                "Tor · I2P · VPN NAT  —  live against Orbot / i2pd",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        host.openConfigureSubScreen(ConfigureScreens.SUB_HUB);
                    }
                }));

        col.addView(UiFactory.label(ctx,
                "Tor is an in-APK daemon (Guardian Project libtor.so 0.4.9.18). Orbot is optional if you already run it. I2P still needs i2pd / I2P Android. Full-tunnel modes NAT TCP/UDP through TunNatEngine.",
                12f, UiFactory.COLOR_MUTED, false, false));

        // ---- TOR ----
        col.addView(UiFactory.categoryTitle(ctx, "Tor"));
        LinearLayout torCard = UiFactory.card(ctx, UiFactory.COLOR_PURPLE);
        final TextView torStatus = UiFactory.label(ctx, TorCore.status(), 13.5f,
                TorCore.isSocksUp() ? UiFactory.COLOR_EMERALD : UiFactory.COLOR_AMBER, true, false);
        torCard.addView(torStatus);
        torCard.addView(UiFactory.iconSwitchRow(ctx, "T", "Route through Tor",
                "All outbound TCP via Orbot SOCKS. .onion uses ATYP domain.",
                cfg.torEnabled, new UiFactory.ToggleListener() {
                    @Override public void onToggled(boolean c) {
                        cfg.torEnabled = c;
                        host.persistAndReload("Tor=" + c);
                    }
                }));
        LinearLayout torBtns = new LinearLayout(ctx);
        torBtns.setOrientation(LinearLayout.HORIZONTAL);
        Button torStart = UiFactory.actionButton(ctx, "Start Tor", UiFactory.COLOR_SKY, UiFactory.COLOR_BG, UiFactory.COLOR_SKY);
        Button torNym = UiFactory.actionButton(ctx, "NEWNYM", UiFactory.COLOR_CARD, UiFactory.COLOR_TEXT, UiFactory.COLOR_BORDER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.rightMargin = UiFactory.dp(ctx, 8);
        torStart.setLayoutParams(blp);
        torNym.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        torStart.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.getBgExecutor().execute(new Runnable() {
                    @Override public void run() {
                        cfg.torEnabled = true;
                        TorCore.ensure(ctx, cfg);
                        final String s = TorCore.status();
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            @Override public void run() {
                                torStatus.setText(s);
                                torStatus.setTextColor(TorCore.isSocksUp() ? UiFactory.COLOR_EMERALD : UiFactory.COLOR_AMBER);
                                host.persistAndReload("Tor ensure");
                                Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                });
            }
        });
        torNym.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.getBgExecutor().execute(new Runnable() {
                    @Override public void run() {
                        final String s = TorCore.newNym(null, cfg);
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            @Override public void run() {
                                torStatus.setText(s);
                                Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                });
            }
        });
        torBtns.addView(torStart);
        torBtns.addView(torNym);
        torCard.addView(torBtns);
        Button torMore = UiFactory.actionButton(ctx, "Tor settings", UiFactory.COLOR_SURFACE, UiFactory.COLOR_SKY, UiFactory.COLOR_BORDER);
        torMore.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.openConfigureSubScreen(InviZibleModuleScreens.SUB_TOR_EXPANDED);
            }
        });
        torCard.addView(torMore);
        col.addView(torCard);

        // ---- I2P ----
        col.addView(UiFactory.categoryTitle(ctx, "I2P"));
        LinearLayout i2pCard = UiFactory.card(ctx, UiFactory.COLOR_PURPLE);
        final TextView i2pStatus = UiFactory.label(ctx, I2pCore.status(), 13.5f,
                I2pCore.isUp() ? UiFactory.COLOR_EMERALD : UiFactory.COLOR_AMBER, true, false);
        i2pCard.addView(i2pStatus);
        i2pCard.addView(UiFactory.iconSwitchRow(ctx, "I", "Route .i2p through I2P",
                "SAM STREAM + HTTP :" + cfg.i2pHttpProxyPort + " + SOCKS :" + cfg.i2pSocksProxyPort,
                cfg.i2pEnabled, new UiFactory.ToggleListener() {
                    @Override public void onToggled(boolean c) {
                        cfg.i2pEnabled = c;
                        host.persistAndReload("I2P=" + c);
                    }
                }));
        Button i2pStart = UiFactory.actionButton(ctx, "Start I2P router", UiFactory.COLOR_SKY, UiFactory.COLOR_BG, UiFactory.COLOR_SKY);
        i2pStart.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.getBgExecutor().execute(new Runnable() {
                    @Override public void run() {
                        cfg.i2pEnabled = true;
                        I2pCore.ensure(ctx, cfg);
                        final String s = I2pCore.status();
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            @Override public void run() {
                                i2pStatus.setText(s);
                                i2pStatus.setTextColor(I2pCore.isUp() ? UiFactory.COLOR_EMERALD : UiFactory.COLOR_AMBER);
                                host.persistAndReload("I2P ensure");
                                Toast.makeText(ctx, s, Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                });
            }
        });
        i2pCard.addView(i2pStart);
        Button i2pMore = UiFactory.actionButton(ctx, "I2P settings", UiFactory.COLOR_SURFACE, UiFactory.COLOR_SKY, UiFactory.COLOR_BORDER);
        i2pMore.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.openConfigureSubScreen(InviZibleModuleScreens.SUB_PURPLE_I2P);
            }
        });
        i2pCard.addView(i2pMore);
        col.addView(i2pCard);

        // ---- VPN ----
        col.addView(UiFactory.categoryTitle(ctx, "VPN"));
        LinearLayout vpnCard = UiFactory.card(ctx, UiFactory.COLOR_SKY);
        boolean nat = TunNatEngine.wantsForward(cfg);
        boolean running = SkidEventBus.isRunning() && !SkidEventBus.isPaused();
        vpnCard.addView(UiFactory.label(ctx,
                (running ? "TUN up  " : "TUN down  ") + SkidEventBus.getStatusLine(),
                13.5f, running ? UiFactory.COLOR_EMERALD : UiFactory.COLOR_MUTED, true, false));
        vpnCard.addView(UiFactory.label(ctx,
                "Mode " + cfg.mode + "  ·  NAT " + (nat ? "TCP/UDP forward" : "DNS-only (no forward)")
                        + "\n" + SkidEventBus.getActiveTunAddress(),
                12f, UiFactory.COLOR_MUTED, false, true));
        vpnCard.addView(UiFactory.iconSwitchRow(ctx, "K", "Kill switch / lockdown",
                "Strict default route + refuse direct if proxy is down",
                cfg.proxyLockdown && cfg.strictRoute, new UiFactory.ToggleListener() {
                    @Override public void onToggled(boolean c) {
                        cfg.proxyLockdown = c;
                        cfg.strictRoute = c;
                        host.persistAndReload("Lockdown=" + c);
                    }
                }));
        col.addView(vpnCard);

        host.getBgExecutor().execute(new Runnable() {
            @Override public void run() {
                if (cfg.torEnabled) TorCore.ensure(ctx, cfg);
                if (cfg.i2pEnabled) I2pCore.ensure(ctx, cfg);
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override public void run() {
                        torStatus.setText(TorCore.status());
                        torStatus.setTextColor(TorCore.isSocksUp() ? UiFactory.COLOR_EMERALD : UiFactory.COLOR_AMBER);
                        i2pStatus.setText(I2pCore.status());
                        i2pStatus.setTextColor(I2pCore.isUp() ? UiFactory.COLOR_EMERALD : UiFactory.COLOR_AMBER);
                    }
                });
            }
        });

        sv.addView(col);
        return sv;
    }
}
