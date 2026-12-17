package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.Tools.dialogOnUiThread;
import static net.kdt.pojavlaunch.Tools.hasMods;
import static net.kdt.pojavlaunch.Tools.hasNoOnlineProfileDialog;
import static net.kdt.pojavlaunch.Tools.hasOnlineProfile;
import static net.kdt.pojavlaunch.Tools.openPath;
import static net.kdt.pojavlaunch.Tools.runOnUiThread;
import static net.kdt.pojavlaunch.Tools.shareLog;

import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.mcVersionSpinner;

import net.kdt.pojavlaunch.CustomControlsActivity;
import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;
import net.kdt.pojavlaunch.modloaders.LWJGL3ifyUtils;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper;
import net.kdt.pojavlaunch.ui.UiMotion;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.util.List;

public class MainMenuFragment extends Fragment {
    public static final String TAG = "MainMenuFragment";

    private mcVersionSpinner mVersionSpinner;

    public MainMenuFragment(){
        super(R.layout.fragment_launcher);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Button mOfflineLoginButton = view.findViewById(R.id.offline_login_button);
        Button mAutoModButton = view.findViewById(R.id.auto_mod_button);
        Button mCustomControlButton = view.findViewById(R.id.custom_control_button);
        Button mInstallJarButton = view.findViewById(R.id.install_jar_button);
        Button mShareLogsButton = view.findViewById(R.id.share_logs_button);
        Button mOpenDirectoryButton = view.findViewById(R.id.open_files_button);
        Button mDeviceInfoButton = view.findViewById(R.id.device_info_button);

        ImageButton mEditProfileButton = view.findViewById(R.id.edit_profile_button);
        Button mPlayButton = view.findViewById(R.id.play_button);
        mVersionSpinner = view.findViewById(R.id.mc_version_spinner);

        mOfflineLoginButton.setOnClickListener(v -> Tools.swapFragment(requireActivity(),
                LocalLoginFragment.class, LocalLoginFragment.TAG, null));

        mAutoModButton.setOnClickListener(v -> Tools.swapFragment(requireActivity(),
                AutoModFragment.class, AutoModFragment.TAG, null));

        mDeviceInfoButton.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                .setTitle(R.string.device_info_title)
                .setMessage(net.kdt.pojavlaunch.ui.ScreenMetrics.describe(requireContext()))
                .setPositiveButton(android.R.string.ok, null)
                .show());

        View[] interactiveViews = new View[]{
                mOfflineLoginButton, mAutoModButton, mCustomControlButton, mInstallJarButton,
                mShareLogsButton, mOpenDirectoryButton, mDeviceInfoButton
        };
        for (View interactive : interactiveViews) {
            UiMotion.installInteractive(interactive, false, 20f);
        }
        UiMotion.installInteractive(mEditProfileButton, false, 18f);
        UiMotion.installInteractive(mPlayButton, true, 30f);
        mVersionSpinner.setFocusable(true);
        mOfflineLoginButton.setNextFocusForwardId(R.id.auto_mod_button);
        mAutoModButton.setNextFocusForwardId(R.id.custom_control_button);
        mCustomControlButton.setNextFocusForwardId(R.id.install_jar_button);
        mInstallJarButton.setNextFocusForwardId(R.id.share_logs_button);
        mShareLogsButton.setNextFocusForwardId(R.id.open_files_button);
        mOpenDirectoryButton.setNextFocusForwardId(R.id.device_info_button);
        mDeviceInfoButton.setNextFocusForwardId(R.id.mc_version_spinner);
        mVersionSpinner.setNextFocusForwardId(R.id.edit_profile_button);
        mEditProfileButton.setNextFocusForwardId(R.id.play_button);
        UiMotion.staggerIn(mOfflineLoginButton, mAutoModButton, mCustomControlButton, mInstallJarButton,
                mShareLogsButton, mOpenDirectoryButton, mDeviceInfoButton, mVersionSpinner, mEditProfileButton, mPlayButton);
        mCustomControlButton.setOnClickListener(v -> startActivity(new Intent(requireContext(), CustomControlsActivity.class)));
        if (Tools.hasPlayableProfile()) {
            mInstallJarButton.setOnClickListener(v -> runInstallerWithConfirmation(false));
            mInstallJarButton.setOnLongClickListener(v -> {
                runInstallerWithConfirmation(true);
                return true;
            });
        } else mInstallJarButton.setOnClickListener(v -> hasNoOnlineProfileDialog(requireActivity()));
        mEditProfileButton.setOnClickListener(v -> mVersionSpinner.openProfileEditor(requireActivity()));

        mPlayButton.setOnClickListener(v -> {
            if (Tools.hasMods("sodium") && !(LauncherPreferences.DEFAULT_PREF.getBoolean("sodium_override", false))) {
                AlertDialog sodiumWarningDialog = new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.sodium_warning_title)
                        .setMessage(R.string.sodium_warning_message)
                        .setNeutralButton(R.string.delete_sodium, (d,w)-> {
                            Tools.deleteSodiumMods();
                            ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
                        })
                        .create();
                sodiumWarningDialog.show();
            } else ExtraCore.setValue(ExtraConstants.LAUNCH_GAME, true);
        });

        mShareLogsButton.setOnClickListener((v) -> shareLog(requireContext()));

        mOpenDirectoryButton.setOnClickListener((v)-> {
            if (Tools.isDemoProfile(v.getContext())){ // Say a different message when on demo profile since they might see the hidden demo folder
                hasNoOnlineProfileDialog(getActivity(), getString(R.string.demo_unsupported), getString(R.string.change_account));
            } else if (!Tools.hasPlayableProfile()) { // Otherwise display the generic pop-up to log in
                hasNoOnlineProfileDialog(requireActivity());
            } else openPath(v.getContext(), getCurrentProfileDirectory(), false);

        });


    }

    private File getCurrentProfileDirectory() {
        String currentProfile = LauncherPreferences.DEFAULT_PREF.getString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, null);
        if(!Tools.isValidString(currentProfile)) return new File(Tools.DIR_GAME_NEW);
        LauncherProfiles.load();
        MinecraftProfile profileObject = LauncherProfiles.mainProfileJson.profiles.get(currentProfile);
        if(profileObject == null) return new File(Tools.DIR_GAME_NEW);
        return Tools.getGameDirPath(profileObject);
    }

    @Override
    public void onResume() {
        super.onResume();
        mVersionSpinner.reloadProfiles();
    }

    private void runInstallerWithConfirmation(boolean isCustomArgs) {
        if (ProgressKeeper.getTaskCount() == 0)
            Tools.installMod(requireActivity(), isCustomArgs);
        else
            Toast.makeText(requireContext(), R.string.tasks_ongoing, Toast.LENGTH_LONG).show();
    }
}
