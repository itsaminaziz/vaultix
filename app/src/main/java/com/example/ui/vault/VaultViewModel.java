package com.example.ui.vault;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import com.example.data.repository.VaultRepository;
import com.example.domain.model.ImportState;
import com.example.domain.model.MediaFilter;
import com.example.domain.model.VaultMediaItem;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ViewModel for VaultFragment exposing reactive filtered media, multi-select state,
 * theme popover open state (preserved seamlessly across circular theme transitions),
 * unseen intruder capture badge count, and background import progress.
 */
public class VaultViewModel extends ViewModel {

    private final VaultRepository repository;
    private final MutableLiveData<MediaFilter> filterLiveData = new MutableLiveData<>(MediaFilter.ALL);
    private final MutableLiveData<Set<String>> selectedIdsLiveData = new MutableLiveData<>(Collections.emptySet());
    private final MutableLiveData<Boolean> unseenBannerDismissed = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> themePopoverOpen = new MutableLiveData<>(false);
    private final LiveData<List<VaultMediaItem>> mediaItemsLiveData;

    public VaultViewModel(VaultRepository repository) {
        this.repository = repository;
        this.mediaItemsLiveData = Transformations.switchMap(filterLiveData, repository::observeMedia);
    }

    public LiveData<MediaFilter> observeFilter() {
        return filterLiveData;
    }

    public MediaFilter getCurrentFilter() {
        MediaFilter f = filterLiveData.getValue();
        return f != null ? f : MediaFilter.ALL;
    }

    public void setFilter(MediaFilter filter) {
        if (filter != filterLiveData.getValue()) {
            filterLiveData.setValue(filter);
            clearSelection();
        }
    }

    public LiveData<List<VaultMediaItem>> observeMediaItems() {
        return mediaItemsLiveData;
    }

    public LiveData<Set<String>> observeSelectedIds() {
        return selectedIdsLiveData;
    }

    public LiveData<Integer> observeUnseenCaptureCount() {
        return repository.observeUnseenCaptureCount();
    }

    public LiveData<Boolean> observeUnseenBannerDismissed() {
        return unseenBannerDismissed;
    }

    public void dismissUnseenBanner() {
        unseenBannerDismissed.setValue(true);
    }

    public LiveData<Boolean> observeThemePopoverOpen() {
        return themePopoverOpen;
    }

    public boolean isThemePopoverOpen() {
        return Boolean.TRUE.equals(themePopoverOpen.getValue());
    }

    public void setThemePopoverOpen(boolean open) {
        if (isThemePopoverOpen() != open) {
            themePopoverOpen.setValue(open);
        }
    }

    public LiveData<ImportState> observeImportState() {
        return repository.observeImportState();
    }

    public boolean isInSelectionMode() {
        Set<String> set = selectedIdsLiveData.getValue();
        return set != null && !set.isEmpty();
    }

    public void toggleSelection(String itemId) {
        Set<String> next = new HashSet<>(getSelectedIdsSnapshot());
        if (!next.remove(itemId)) {
            next.add(itemId);
        }
        selectedIdsLiveData.setValue(Collections.unmodifiableSet(next));
    }

    public void selectAllVisible() {
        List<VaultMediaItem> current = mediaItemsLiveData.getValue();
        if (current == null || current.isEmpty()) return;
        Set<String> selected = getSelectedIdsSnapshot();
        if (selected.size() == current.size()) {
            clearSelection();
            return;
        }
        Set<String> all = new HashSet<>(current.size());
        for (VaultMediaItem item : current) {
            all.add(item.id);
        }
        selectedIdsLiveData.setValue(Collections.unmodifiableSet(all));
    }

    public void clearSelection() {
        selectedIdsLiveData.setValue(Collections.emptySet());
    }

    public Set<String> getSelectedIdsSnapshot() {
        Set<String> current = selectedIdsLiveData.getValue();
        return current != null ? current : Collections.emptySet();
    }

    public static class Factory implements ViewModelProvider.Factory {
        private final VaultRepository repository;

        public Factory(VaultRepository repository) {
            this.repository = repository;
        }

        @NonNull
        @Override
        @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
            if (modelClass.isAssignableFrom(VaultViewModel.class)) {
                return (T) new VaultViewModel(repository);
            }
            throw new IllegalArgumentException("Unknown ViewModel class: " + modelClass.getName());
        }
    }
}
