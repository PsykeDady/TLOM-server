package it.tlom.purchase;

import java.util.List;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/api/v1/me/purchases")
@Produces(MediaType.APPLICATION_JSON)
@Authenticated
public class PurchaseHistoryRest {
    @Inject PurchaseService purchaseService;

    @GET
    public List<Purchase> purchases() {
        return purchaseService.purchases();
    }
}
