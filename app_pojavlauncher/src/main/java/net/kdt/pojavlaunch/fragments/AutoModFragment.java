package net.kdt.pojavlaunch.fragments;

import android.app.Activity;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.automod.ModrinthAutoImporter;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Auto mod import UI backed by the official Modrinth API. */
public class AutoModFragment extends Fragment {
    public static final String TAG = "AutoModFragment";

    private EditText mKeyword;
    private EditText mVersion;
    private Spinner mLoader;
    private CheckBox mOverwrite;
    private Button mImportButton;
    private TextView mLog;
    private ExecutorService mExecutor;

    public AutoModFragment() {
        super(R.layout.fragment_auto_mod);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mKeyword = view.findViewById(R.id.auto_mod_keyword);
        mVersion = view.findViewById(R.id.auto_mod_version);
        mLoader = view.findViewById(R.id.auto_mod_loader);
        mOverwrite = view.findViewById(R.id.auto_mod_overwrite);
        mImportButton = view.findViewById(R.id.auto_mod_import_button);
        mLog = view.findViewById(R.id.auto_mod_log);
        mLog.setMovementMethod(new ScrollingMovementMethod());

        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                R.layout.item_auto_mod_spinner, new String[]{"fabric", "forge", "neoforge"});
        adapter.setDropDownViewResource(R.layout.item_auto_mod_spinner);
        mLoader.setAdapter(adapter);

        boolean overwrite = LauncherPreferences.DEFAULT_PREF != null
                && LauncherPreferences.DEFAULT_PREF.getBoolean("auto_mod_overwrite", false);
        mOverwrite.setChecked(overwrite);
        mOverwrite.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (LauncherPreferences.DEFAULT_PREF != null) {
                LauncherPreferences.DEFAULT_PREF.edit()
                        .putBoolean("auto_mod_overwrite", isChecked).apply();
            }
        });

        mExecutor = Executors.newSingleThreadExecutor();
        mImportButton.setOnClickListener(v -> startImport());
    }

    private void startImport() {
        String keyword = mKeyword.getText().toString().trim();
        String version = mVersion.getText().toString().trim();
        String loader = String.valueOf(mLoader.getSelectedItem());
        if (keyword.isEmpty() || version.isEmpty()) {
            String message = getString(R.string.auto_mod_need_input);
            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
            mLog.append(message + "\n");
            return;
        }
        File modsDir;
        try {
            modsDir = Tools.getCurrentModsDir();
        } catch (Throwable t) {
            String message = "无法获取当前配置的 mods 目录：" + t.getMessage();
            mLog.append(message + "\n");
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
            return;
        }
        final boolean overwrite = mOverwrite.isChecked();
        final Activity activity = getActivity();
        if (activity == null) return;
        setControlsEnabled(false);
        mImportButton.setEnabled(false);
        mLog.append("=== 自动导入开始 ===\n");

        final ModrinthAutoImporter importer = new ModrinthAutoImporter();
        if (mExecutor == null || mExecutor.isShutdown()) {
            mExecutor = Executors.newSingleThreadExecutor();
        }
        mExecutor.execute(() -> {
            ModrinthAutoImporter.Result result = importer.importMod(keyword, version, loader, overwrite, modsDir,
                    line -> postLog(activity, line));
            postLog(activity, result.success
                    ? (result.skipped ? "结果：已跳过（同名文件存在）" : "结果：导入成功")
                    : "结果：失败 - " + result.error);
            activity.runOnUiThread(() -> {
                if (mImportButton == null) return;
                setControlsEnabled(true);
                mImportButton.setEnabled(true);
                Toast.makeText(activity, result.success
                        ? (result.skipped ? "已跳过：文件已存在" : "模组导入完成")
                        : ("导入失败：" + result.error), Toast.LENGTH_LONG).show();
            });
        });
    }

    private void postLog(Activity activity, String line) {
        activity.runOnUiThread(() -> {
            if (mLog != null && line != null) {
                mLog.append(line);
                if (!line.endsWith("\n")) mLog.append("\n");
            }
        });
    }

    private void setControlsEnabled(boolean enabled) {
        mKeyword.setEnabled(enabled);
        mVersion.setEnabled(enabled);
        mLoader.setEnabled(enabled);
        mOverwrite.setEnabled(enabled);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (mExecutor != null) {
            mExecutor.shutdownNow();
            mExecutor = null;
        }
    }
}
