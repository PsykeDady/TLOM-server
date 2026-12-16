package it.tlom.player;

import io.quarkus.security.Authenticated;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.Locale;
import java.util.Arrays;

@Path("/api/v1/avatar")
@Produces(MediaType.APPLICATION_JSON)
@Authenticated
public class AvatarCatalogRest {
    @Inject SecurityIdentity securityIdentity;

    @GET
    @Path("/catalog")
    public Catalog catalog() {
        var slots = new java.util.ArrayList<>(
            List.of(slot("SKIN", "Pelle", "skin-light", "skin-medium", "skin-dark", "skin-pale"),
                slot("EYES", "Occhi", "eyes-green", "eyes-brown", "eyes-black", "eyes-blue", "eyes-ice"),
                slot("HAIR_COLOR", "Colore capelli", "hair-blonde", "hair-carrot", "hair-brown", "hair-black",
                    "hair-white"),
                slot("HAIR_STYLE", "Capelli", "hair-short", "hair-long"),
                slot("FACE_HAIR", "Peli facciali", "face-clean", "face-long-beard", "face-goatee", "face-sideburns",
                    "face-mustache"),
                slot("HAT", "Copricapo", "hat-none", "hat-farmer", "hat-soldier", "hat-mage", "hat-druid"),
                slot("TOP", "Outfit superiore", "top-farmer", "top-soldier", "top-apprentice", "top-mage", "top-cleric",
                    "top-druid"),
                slot("LOWER", "Gambe", "lower-farmer", "lower-soldier", "lower-cleric", "lower-druid"),
                slot("SHOES", "Scarpe", "shoes-brown", "shoes-grey", "shoes-red", "shoes-mixed", "shoes-sneakers"),
                slot("WEAPON", "Arma", "weapon-none", "weapon-sword", "weapon-staff", "weapon-bow", "weapon-pc")));
        List<Asset> premium = List.<Asset>of();
        if (securityIdentity.hasRole("premium-avatar") || securityIdentity.hasRole("admin")) {
            premium = List.<Asset>of(catalogAsset("hair-pink", "HAIR_COLOR", "premium"));
            for (int i = 0; i < slots.size(); i++) {
                if ("HAIR_COLOR".equals(slots.get(i).id())) {
                    var extended = new java.util.ArrayList<Asset>(slots.get(i).assets());
                    extended.addAll(premium);
                    slots.set(i,
                        new Slot(
                            slots.get(i).id(), slots.get(i).labelKey(), slots.get(i).label(), List.copyOf(extended)));
                    break;
                }
            }
        }
        return new Catalog(List.copyOf(slots), premium);
    }

    private static Slot slot(String id, String label, String... assetIds) {
        return new Slot(id, "avatar.slot." + id.toLowerCase(Locale.ROOT), label,
            Arrays.stream(assetIds).map(assetId -> catalogAsset(assetId, id, "base")).toList());
    }

    private static Asset catalogAsset(String id, String slot, String tier) {
        return new Asset(
            id, slot, "avatar.asset." + id, id, tier, pixelSvg(id), slot.equals("HAIR_COLOR") ? assetColor(id) : null);
    }

    @GET
    @Path("/assets/{assetId}.svg")
    @Produces("image/svg+xml")
    public Response asset(@PathParam("assetId") String assetId) {
        if ("hair-pink".equals(assetId)
            && !(securityIdentity.hasRole("premium-avatar") || securityIdentity.hasRole("admin"))) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        if (!isBaseAsset(assetId)) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        return Response.ok(pixelSvg(assetId), "image/svg+xml").build();
    }

    private static boolean isBaseAsset(String id) {
        if (id == null || id.equals("weapon-sickle") || id.equals("hat-cleric"))
            return false;
        return id.startsWith("body-") || id.startsWith("skin-") || id.startsWith("eyes-") || id.startsWith("hair-")
            || id.startsWith("face-") || id.startsWith("hat-") || id.startsWith("top-") || id.startsWith("lower-")
            || id.startsWith("shoes-") || id.startsWith("weapon-");
    }

    private static String pixelSvg(String id) {
        String color = assetColor(id);
        String shape;
        if (id.startsWith("skin-") || id.startsWith("body-"))
            shape = skin(color);
        else if (id.startsWith("eyes-"))
            shape = eyes(color);
        else if (id.startsWith("hair-"))
            shape = hair(id, color);
        else if (id.startsWith("face-"))
            shape = facialHair(id);
        else if (id.startsWith("hat-"))
            shape = hat(id, color);
        else if (id.startsWith("top-"))
            shape = top(id, color);
        else if (id.startsWith("lower-"))
            shape = lower(id, color);
        else if (id.startsWith("shoes-"))
            shape = shoes(id, color);
        else
            shape = weapon(id, color);
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 32 40\" shape-rendering=\"crispEdges\">" + shape
            + "</svg>";
    }

    private static String assetColor(String id) {
        return switch (id) {
            case "eyes-green" -> "#50fa7b";
            case "eyes-brown" -> "#a66b46";
            case "eyes-black" -> "#202020";
            case "eyes-blue" -> "#51a7ff";
            case "eyes-ice" -> "#a9efff";
            case "hair-blonde" -> "#dccb77";
            case "hair-carrot" -> "#c96b32";
            case "hair-brown" -> "#70462f";
            case "hair-black" -> "#25242a";
            case "hair-white" -> "#e8e6df";
            case "hair-pink" -> "#ff79c6";
            case "skin-light" -> "#f1c7a5";
            case "skin-medium" -> "#c58c64";
            case "skin-dark" -> "#71503a";
            case "skin-pale" -> "#ead6bd";
            case "top-soldier", "top-cleric", "hat-soldier", "lower-soldier", "lower-cleric", "shoes-grey" -> "#777f8e";
            case "top-apprentice" -> "#52659e";
            case "top-mage", "hat-mage" -> "#6f63c8";
            case "top-druid", "lower-druid", "hat-druid" -> "#6f8f43";
            case "top-farmer", "hat-farmer" -> "#a67646";
            case "lower-farmer" -> "#546044";
            case "shoes-brown", "shoes-mixed" -> "#67452f";
            case "shoes-sneakers" -> "#cc4e57";
            case "shoes-red" -> "#a54a68";
            case "weapon-sword" -> "#b9c3cf";
            case "weapon-staff" -> "#8b5a36";
            case "weapon-bow" -> "#9b7046";
            default -> "#303247";
        };
    }

    private static String path(String color, String shape) {
        return "<path fill=\"" + color + "\" d=\"" + shape + "\"/>";
    }

    private static String skin(String color) {
        boolean darkSkin = color.equals("#71503a");
        String mouth = darkSkin ? "#3d2327" : "#774c46";
        String lip = darkSkin ? "#ad785f" : "#ac6d61";
        return path("#29202c", "M11 6h10v2h3v4h1v7h-2v3h3v2h2v8h-5v4h1v3H8v-3h1v-4H4v-8h2v-2h3v-3H7v-7h1V8h3z")
            + path(color, "M11 8h10v2h2v5h1v3h-2v3h-3v3h-6v-3h-3v-3H8v-3h1v-5h2zM5 28h4v3H5zm18 0h4v3h-4z")
            + path(mouth, "M13 18h6v1h-6z") + path(lip, "M14 19h4v1h-4z")
            + "<path fill=\"#fff1d7\" opacity=\".28\" d=\"M15 15h2v2h-2z\"/>";
    }

    private static String eyes(String color) {
        return path("#fff2dc", "M10 14h4v3h-4zm8 0h4v3h-4z") + path(color, "M12 14h2v3h-2zm6 0h2v3h-2z");
    }

    private static String hair(String id, String color) {
        String shortCut = "M11 5h10v2h3v7h-3v-3h-3V9h-4v2h-3v3H8V8h3z";
        return path(color, switch (id) {
            case "hair-short" -> shortCut;
            case "hair-long" -> shortCut + "M8 12h2v10H7v-7h1zm14 0h2v3h1v7h-3z";
            default -> "M8 11h16v16H8z";
        });
    }

    private static String facialHair(String id) {
        String shape = switch (id) {
            case "face-long-beard" -> "M10 18h2v2h8v-2h2v5h-2v3h-2v2h-4v-2h-2v-3h-2z";
            case "face-goatee" -> "M14 20h4v4h-4z";
            case "face-sideburns" -> "M9 13h2v6H9zm12 0h2v6h-2z";
            case "face-mustache" -> "M13 17h6v1h2v2h-4v-1h-2v1h-4v-2h2z";
            default -> "";
        };
        return path("#594233", shape);
    }

    private static String hat(String id, String color) {
        String shape = switch (id) {
            case "hat-farmer" -> "M11 4h10v2h2v3h4v2H5V9h4V6h2z";
            case "hat-soldier" -> "M11 3h10v2h3v3h1v6h-2v-3H9v3H7V8h1V5h3z";
            case "hat-mage" -> "M17 1h3v2h-2v2h2v2h3v3h4v2H5v-2h6V7h3V4h3z";
            case "hat-druid" -> "M20 1h6v2h-4v2h-2v2h3v2h2v2h2v2H5v-2h2V9h2V7h3V5h4V3h4z";
            default -> "";
        };
        return path(color, shape) + switch (id) {
            case "hat-soldier" -> path("#b1b9c7", "M11 5h10v1H11zm2 4h6v1h-6z") + path("#454e5e", "M9 10h14v1H9z");
            case "hat-druid" -> path("#3b5031", "M8 10h16v2H8z");
            default -> "";
        };
    }

    private static String top(String id, String color) {
        if (id.equals("top-apprentice") || id.equals("top-mage")) {
            String trim = id.equals("top-apprentice") ? "#a9bbdc" : "#e1bd71";
            return path(color, "M9 22h4v2h6v-2h4v2h3v4h-4v3h1v3h1v3H8v-3h1v-3h1v-3H6v-4h3z")
                + path("#38324f", "M10 28h12v2H10zm5 2h2v4h-2z")
                + path(trim, "M13 23h2v2h2v-2h2v2h-2v2h-2v-2h-2zM8 35h16v1H8z");
        }
        if (id.equals("top-soldier") || id.equals("top-cleric")) {
            String plates = path("#454e5e", "M8 22h5v2h6v-2h5v1h3v5h-4v2H9v-2H5v-5h3z")
                + path(color, "M8 23h4v1h8v-1h4v1h2v3h-4v2H10v-2H6v-3h2z")
                + path("#abb4c2", "M7 24h4v1H7zm14 0h4v1h-4zM11 26h10v1H11z");
            if (id.equals("top-cleric")) {
                return plates + path("#edece4", "M13 24h6v6h-6z")
                    + path("#a53d46", "M15 25h2v1h1v1h-1v2h-2v-2h-1v-1h1z");
            }
            return plates;
        }
        String detail = switch (id) {
            case "top-druid" -> "M19 23h2v2h-2v2h-2v2h-2v2h-2v-3h2v-2h2v-2h2z";
            default -> "M11 23h2v3h6v-3h2v8H11z";
        };
        return path(color, "M9 22h4v2h6v-2h4v2h3v4h-4v3H10v-3H6v-4h3z")
            + path(id.equals("top-farmer") ? "#55718b" : "#b99761", detail) + path("#3a302c", "M10 28h12v1H10z")
            + path("#dfb868", "M15 28h2v1h-2z");
    }

    private static String lower(String id, String color) {
        String greaves = path(color, "M10 29h12v3h-1v5h-4v-4h-2v4h-4v-5h-1z");
        if (id.equals("lower-cleric")) {
            return greaves + path("#edece4", "M13 29h6v5h-2v-1h-2v1h-2z") + path("#a53d46", "M15 29h2v3h-2z");
        }
        return greaves;
    }

    private static String shoes(String id, String color) {
        return path(color, "M11 35h4v3H9v-2h2z")
            + path(id.equals("shoes-mixed") ? "#bd93f9" : color, "M17 35h4v1h2v2h-6z")
            + path(id.equals("shoes-sneakers") ? "#fff5e8" : "#2a2331", "M9 38h6v1H9zm8 0h6v1h-6z")
            + (id.equals("shoes-sneakers") ? path("#fff5e8", "M11 36h3v1h-3zm7 0h3v1h-3z") : "");
    }

    private static String weapon(String id, String color) {
        return switch (id) {
            case "weapon-sword" ->
                shield() + path(color, "M25 10h2v1h1v14h-4V11h1z")
                    + path("#e2b46b", "M22 25h8v2h-3v1h-2v-1h-3zm2 6h3v2h-3z");
            case "weapon-staff" ->
                spellbook() + path(color, "M24 9h2v19h-2zm0 22h2v8h-2z") + path("#87decb", "M23 8h4v4h-4z");
            case "weapon-bow" ->
                arrow() + path(color, "M24 13h2v2h2v3h2v5h1v5h-1v4h-2v3h-2v2h-2v-2h2v-4h2v-4h1v-3h-1v-5h-2v-3h-2z")
                    + path("#c4ad93", "M24 14h1v14h-1zm0 17h1v5h-1z");
            case "weapon-pc" ->
                path("#33394b", "M12 21h15v1h1v8h3v3H10v-2h2z") + path("#080f13", "M13 22h13v8H13z")
                    + path("#58d78a", "M14 23h4v1h-4zm5 0h5v1h-5zm-4 2h7v1h-7zm0 2h3v1h-3zm4 0h6v1h-6z")
                    + path("#33394b", "M11 30h20v1H11z") + path("#9ba5bc", "M12 31h17v1H12z")
                    + path("#dbe0e7", "M10 32h21v1H10z");
            default -> "";
        };
    }

    private static String shield() {
        return path("#292737", "M1 22h10v2h1v7h-2v3H8v2H4v-2H2v-3H0v-7h1z")
            + path("#a6b6cf", "M2 23h8v2h1v5H9v3H7v2H5v-2H3v-3H1v-5h1z")
            + path("#424f69", "M3 24h6v2h1v3H8v3H6v1H5v-2H3v-2H2v-3h1z")
            + path("#dfb569", "M5 25h2v2h2v2H7v2H5v-2H3v-2h2z");
    }

    private static String spellbook() {
        return path("#362437", "M1 24h4v1h2v-1h4v8H7v1H5v-1H1z") + path("#efdfbb", "M2 24h3v1h2v-1h3v6H7v1H5v-1H2z")
            + path("#946a85", "M3 26h2v1H3zm4 0h2v1H7zm-4 2h2v1H3zm4 0h2v1H7z");
    }

    private static String arrow() {
        return path("#b68553", "M6 19h1v9H6zm0 12h1v3H6z") + path("#bdc9dc", "M6 17h1v1h1v2H5v-2h1z")
            + path("#555964", "M4 31h2v3H4zm3 0h2v3H7z");
    }

    public record Catalog(List<Slot> slots, List<Asset> premium) {}

    public record Slot(String id, String labelKey, String label, List<Asset> assets) {}

    public record Asset(String id, String slot, String labelKey, String label, String tier, String svg, String color) {}
}
