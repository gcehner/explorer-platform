package com.gregisoft.explorer.tour.api;

import com.gregisoft.explorer.tour.photo.PhotoProcessingException;
import com.gregisoft.explorer.tour.service.PhotoReconciliation;
import com.gregisoft.explorer.tour.service.TourUpdateException;
import io.smallrye.common.annotation.Blocking;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@Blocking
@Path("/api/management/photo-reconciliation")
@Produces(MediaType.APPLICATION_JSON)
public class PhotoReconciliationResource {
    private final PhotoReconciliation reconciliation;
    private final boolean maintenance;

    public PhotoReconciliationResource(PhotoReconciliation reconciliation,
            @ConfigProperty(name = "explorer.photos.maintenance", defaultValue = "false") boolean maintenance) {
        this.reconciliation = reconciliation;
        this.maintenance = maintenance;
    }

    @GET
    public Response inspect() {
        if (!maintenance) throw TourUpdateException.photoError(404, "Photo reconciliation is available in maintenance mode.");
        try {
            return Response.ok(reconciliation.inspect()).header("Cache-Control", "no-store").build();
        } catch (PhotoProcessingException e) {
            throw TourUpdateException.photoError(503, "Photo storage inventory is unavailable.");
        }
    }
}
