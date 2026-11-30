package cz.fitplanner.foods.openfoodfacts;

import cz.fitplanner.foods.openfoodfacts.OffDtos.ProductDto;
import cz.fitplanner.foods.openfoodfacts.OffDtos.ProductResponse;
import cz.fitplanner.foods.openfoodfacts.OffDtos.SearchResponse;
import java.net.URI;
import java.util.Collection;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class OffClient {

    private static final int MAX_PAGE_SIZE = 100;
    private static final String SEARCH_FIELDS = "code,product_name,product_name_cs,brands,quantity";
    private static final String PRODUCT_FIELDS =
            "code,product_name,product_name_cs,brands,quantity,allergens_tags,unique_scans_n,nutriments";

    private final RestClient rest;
    private final String searchBaseUrl;
    private final String productBaseUrl;

    public OffClient(
            @Value("${openfoodfacts.base-url}") String searchBaseUrl,
            @Value("${openfoodfacts.product-base-url}") String productBaseUrl) {
        this.rest = RestClient.builder().defaultHeader("User-Agent", "FitPlanner/0.1").build();
        this.searchBaseUrl = searchBaseUrl;
        this.productBaseUrl = productBaseUrl;
    }

    public SearchResponse search(String query, Collection<String> excludeAllergens, int page, int size) {
        String luceneQuery = "";
        if (query != null && !query.isBlank()) {
            String escaped = query.trim()
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"");
            luceneQuery = "\"" + escaped + "\"";
        }
        if (excludeAllergens != null && !excludeAllergens.isEmpty()) {
            String excluded = excludeAllergens.stream()
                    .map(tag -> "\"" + tag + "\"")
                    .collect(Collectors.joining(" OR "));
            String allergenClause = "NOT allergens:(" + excluded + ")";
            luceneQuery = luceneQuery.isBlank()
                    ? allergenClause
                    : luceneQuery + " AND " + allergenClause;
        }
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(searchBaseUrl + "/search")
                .queryParam("langs", "cs", "en")
                .queryParam("sort_by", "-unique_scans_n")
                .queryParam("fields", SEARCH_FIELDS)
                .queryParam("page_size", Math.min(Math.max(size, 1), MAX_PAGE_SIZE))
                .queryParam("page", page + 1);
        if (!luceneQuery.isBlank()) {
            builder.queryParam("q", luceneQuery);
        }
        URI uri = builder.build().encode().toUri();
        SearchResponse response = rest.get().uri(uri).retrieve().body(SearchResponse.class);
        return response == null ? new SearchResponse(java.util.List.of(), page + 1, 0, 0) : response;
    }

    public ProductDto getProduct(String code) {
        URI uri = UriComponentsBuilder.fromUriString(productBaseUrl + "/api/v2/product/{code}.json")
                .queryParam("fields", PRODUCT_FIELDS)
                .buildAndExpand(code)
                .encode()
                .toUri();
        ProductResponse response = rest.get().uri(uri).retrieve().body(ProductResponse.class);
        return response == null || response.status() != 1 ? null : response.product();
    }
}
