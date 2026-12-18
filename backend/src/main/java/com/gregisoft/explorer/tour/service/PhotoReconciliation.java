package com.gregisoft.explorer.tour.service;

import com.gregisoft.explorer.tour.photo.FileSystemPhotoStorage;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;

@ApplicationScoped
public class PhotoReconciliation {
    private final EntityManager em;
    private final FileSystemPhotoStorage storage;

    public PhotoReconciliation(EntityManager em, FileSystemPhotoStorage storage) {
        this.em = em;
        this.storage = storage;
    }

    /** Run only while writes are paused on all instances and in-flight requests have finished. */
    @Transactional
    public Report inspect() {
        var inventory = storage.inventory(Instant.now().minus(Duration.ofHours(24)));
        var complete = new HashSet<String>();
        for (var bundle : inventory.bundles()) {
            if (bundle.complete()) complete.add(bundle.key());
        }
        var rows = em.createQuery("select p from Photo p order by p.id", com.gregisoft.explorer.tour.entity.Photo.class)
                .getResultList();
        var referenced = new HashSet<String>();
        var missing = new java.util.ArrayList<Long>();
        var legacy = new java.util.ArrayList<Long>();
        for (var photo : rows) {
            if (!photo.hasManagedMedia()) legacy.add(photo.getId());
            else {
                referenced.add(photo.getImageReference());
                if (!complete.contains(photo.getImageReference())) missing.add(photo.getId());
            }
        }
        var orphaned = inventory.bundles().stream().filter(FileSystemPhotoStorage.BundleEntry::complete)
                .map(FileSystemPhotoStorage.BundleEntry::key).filter(key -> !referenced.contains(key)).toList();
        return new Report(List.copyOf(missing), orphaned, inventory.staleStaging(), List.copyOf(legacy));
    }

    public record Report(List<Long> missingOrIncompletePhotoIds, List<String> orphanBundleKeys,
                         List<String> staleStagingEntries, List<Long> legacyPhotoIds) {}
}
