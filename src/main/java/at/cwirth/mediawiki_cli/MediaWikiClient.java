package at.cwirth.mediawiki_cli;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * A client for interacting with the MediaWiki API.
 * This class provides methods to query and update pages on a MediaWiki site.
 */
public class MediaWikiClient {
    
    private static final int MAX_RETRIES = 3;
    private static final long DEFAULT_RETRY_AFTER_SECONDS = 5;
    
    private final String apiUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private String token;
    
    /**
     * Constructs a MediaWikiClient for the given site URL.
     *
     * @param siteUrl The base URL of the MediaWiki site (e.g., "https://www.linzwiki.at/").
     */
    public MediaWikiClient(String siteUrl) {
        // Remove trailing slash if present, then add the standard MediaWiki API path
        String normalizedSiteUrl = siteUrl.endsWith("/") ? siteUrl.substring(0, siteUrl.length() - 1) : siteUrl;
        this.apiUrl = normalizedSiteUrl + "/w/api.php";
        this.httpClient = HttpClient.newBuilder()
                .cookieHandler(new CookieManager())
                .build();
        this.objectMapper = new ObjectMapper();
    }
    
    /**
     * Logs in to the MediaWiki site using the provided credentials.
     *
     * @param username The username for authentication.
     * @param password The password for authentication.
     * @return true if login was successful, false otherwise.
     * @throws IOException If an error occurs during the login process.
     * @throws InterruptedException If the login process is interrupted.
     */
    public boolean login(String username, String password) throws IOException, InterruptedException {
        System.out.println("Starting login process for user: " + username);
        
        // Step 1: Get a login token
        System.out.println("Step 1: Requesting login token...");
        Map<String, String> params = Map.of(
            "action", "query",
            "meta", "tokens",
            "type", "login",
            "format", "json"
        );
        String response = sendGetRequest(params);
        
        // Parse the token from the response
        this.token = extractToken(response, "logintoken");
        
        if (this.token == null) {
            System.err.println("Failed to retrieve login token. Check the API response for errors.");
            return false;
        }
        
        System.out.println("Login token retrieved successfully.");
        
        // Step 2: Send the login request with the token
        System.out.println("Step 2: Sending login request...");
        params = Map.of(
            "action", "login",
            "lgname", username,
            "lgpassword", password,
            "lgtoken", token,
            "format", "json"
        );
        response = sendPostRequest(params);
        
        System.out.println("Login response received.");
        
        // Check if login was successful
        boolean success = isSuccess(response);
        if (!success) {
            System.err.println("Login failed. Check the credentials and API response for errors.");
            printLoginErrorDetails(response);
        } else {
            System.out.println("Login successful!");
        }
        
        return success;
    }
    
    /**
     * Prints detailed error information from the login response.
     *
     * @param response The login response from the API.
     */
    private void printLoginErrorDetails(String response) {
        try {
            JsonNode root = objectMapper.readTree(response);
            JsonNode login = root.path("login");
            
            if (login.has("result")) {
                System.err.println("Login result: " + login.path("result").asText());
            }
            
            if (login.has("reason")) {
                System.err.println("Login reason: " + login.path("reason").asText());
            }
            
            if (root.has("error")) {
                System.err.println("API Error: " + root.path("error").path("info").asText());
            }
            
            System.err.println("Full response: " + response);
        } catch (Exception e) {
            System.err.println("Error parsing login response: " + e.getMessage());
        }
    }
    
    /**
     * Queries a page from the MediaWiki site.
     *
     * @param pageTitle The title of the page to query.
     * @return The content of the page, or null if the page does not exist or an error occurs.
     * @throws IOException If an error occurs during the query process.
     * @throws InterruptedException If the query process is interrupted.
     */
    public String queryPage(String pageTitle) throws IOException, InterruptedException {
        // Handle Special pages differently
        if (pageTitle.startsWith("Special:")) {
            return querySpecialPage(pageTitle);
        }
        
        Map<String, String> params = Map.of(
            "action", "query",
            "prop", "revisions",
            "titles", pageTitle,
            "rvprop", "content",
            "format", "json"
        );
        String response = sendGetRequest(params);
        
        // Parse the page content from the response
        return extractPageContent(response);
    }

    /**
     * Queries a Special page from the MediaWiki site.
     *
     * @param pageTitle The title of the Special page to query (e.g., "Special:Random").
     * @return The content of the page, or null if the page does not exist or an error occurs.
     * @throws IOException If an error occurs during the query process.
     * @throws InterruptedException If the query process is interrupted.
     */
    private String querySpecialPage(String pageTitle) throws IOException, InterruptedException {
        String specialType = pageTitle.substring("Special:".length());
        
        switch (specialType) {
            case "Random":
                return queryRandomPage();
            default:
                System.err.println("Special page type '" + specialType + "' not supported.");
                return null;
        }
    }

    /**
     * Queries a random page from the MediaWiki site.
     *
     * @return The content of a random page, or null if an error occurs.
     * @throws IOException If an error occurs during the query process.
     * @throws InterruptedException If the query process is interrupted.
     */
    private String queryRandomPage() throws IOException, InterruptedException {
        // Step 1: Get a random page title
        Map<String, String> params = Map.of(
            "action", "query",
            "list", "random",
            "rnnamespace", "0",
            "rnlimit", "1",
            "format", "json"
        );
        String response = sendGetRequest(params);
        
        // Extract the random page title from the response
        String randomTitle = extractRandomPageTitle(response);
        if (randomTitle == null) {
            return null;
        }
        
        // Print which random page was selected
        System.out.println("Random page selected: " + randomTitle);
        
        // Step 2: Get the content of the random page
        return queryPage(randomTitle);
    }

    /**
     * Extracts a random page title from the API response.
     *
     * @param response The API response from the random page query.
     * @return The title of a random page, or null if not found.
     */
    private String extractRandomPageTitle(String response) {
        try {
            // Check if response is a plain text error (not JSON)
            if (!response.trim().startsWith("{")) {
                System.err.println("API Error: " + response.trim());
                return null;
            }
            
            JsonNode root = objectMapper.readTree(response);
            
            // Check for errors in the response
            if (root.has("error")) {
                System.err.println("API Error: " + root.path("error").path("info").asText());
                return null;
            }
            
            JsonNode query = root.path("query");
            JsonNode random = query.path("random");
            
            // Get the first random page
            JsonNode page = random.elements().next();
            return page.path("title").asText();
        } catch (Exception e) {
            System.err.println("Error parsing random page title from response: " + e.getMessage());
            System.err.println("Response: " + response);
            return null;
        }
    }
    
    /**
     * Updates a page on the MediaWiki site.
     *
     * @param pageTitle The title of the page to update.
     * @param content The new content for the page.
     * @param summary The edit summary (optional, can be null).
     * @return true if the update was successful, false otherwise.
     * @throws IOException If an error occurs during the update process.
     * @throws InterruptedException If the update process is interrupted.
     */
    public boolean updatePage(String pageTitle, String content, String summary) throws IOException, InterruptedException {
        // Step 1: Get an edit token
        Map<String, String> params = Map.of(
            "action", "query",
            "meta", "tokens",
            "type", "csrf",
            "format", "json"
        );
        String response = sendGetRequest(params);
        
        // Parse the token from the response
        String editToken = extractToken(response, "csrftoken");
        
        if (editToken == null) {
            System.err.println("Failed to retrieve edit token.");
            return false;
        }
        
        // Step 2: Send the edit request
        Map<String, String> editParams = new java.util.HashMap<>();
        editParams.put("action", "edit");
        editParams.put("title", pageTitle);
        editParams.put("text", content);
        editParams.put("token", editToken);
        editParams.put("format", "json");
        
        // Add summary if provided
        if (summary != null && !summary.isEmpty()) {
            editParams.put("summary", summary);
        }
        
        response = sendPostRequest(editParams);
        
        // Check if the edit was successful
        return isSuccess(response);
    }
    
    /**
     * Updates a page on the MediaWiki site (convenience method without summary).
     *
     * @param pageTitle The title of the page to update.
     * @param content The new content for the page.
     * @return true if the update was successful, false otherwise.
     * @throws IOException If an error occurs during the update process.
     * @throws InterruptedException If the update process is interrupted.
     */
    public boolean updatePage(String pageTitle, String content) throws IOException, InterruptedException {
        return updatePage(pageTitle, content, null);
    }
    
    /**
     * Sends a GET request to the MediaWiki API with rate limit retry handling.
     *
     * @param params The parameters for the API request.
     * @return The response from the API.
     * @throws IOException If an error occurs during the request.
     * @throws InterruptedException If the request is interrupted.
     */
    private String sendGetRequest(Map<String, String> params) throws IOException, InterruptedException {
        return sendGetRequest(params, 0);
    }

    /**
     * Sends a GET request to the MediaWiki API with retry logic for rate limits.
     *
     * @param params The parameters for the API request.
     * @param retryCount The current retry attempt count.
     * @return The response from the API.
     * @throws IOException If an error occurs during the request.
     * @throws InterruptedException If the request is interrupted.
     */
    private String sendGetRequest(Map<String, String> params, int retryCount) throws IOException, InterruptedException {
        String queryString = buildQueryString(params);
        String url = apiUrl + "?" + queryString;
        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();
        
        HttpResponse<String> httpResponse = httpClient.send(httpRequest, BodyHandlers.ofString(StandardCharsets.UTF_8));
        
        // Handle rate limiting (HTTP 429 Too Many Requests)
        if (httpResponse.statusCode() == 429) {
            if (retryCount >= MAX_RETRIES) {
                System.err.println("Rate limit exceeded after " + MAX_RETRIES + " retries. Please wait before trying again.");
                return null;
            }
            
            // Parse Retry-After header if present, default to 5 seconds
            long retryAfter = DEFAULT_RETRY_AFTER_SECONDS;
            String retryAfterHeader = httpResponse.headers().firstValue("Retry-After").orElse(null);
            if (retryAfterHeader != null) {
                try {
                    retryAfter = Long.parseLong(retryAfterHeader);
                } catch (NumberFormatException e) {
                    // Keep default if parsing fails
                }
            }
            
            System.out.println("Rate limit hit (HTTP 429). Retrying after " + retryAfter + " seconds...");
            Thread.sleep(retryAfter * 1000);
            return sendGetRequest(params, retryCount + 1);
        }
        
        return httpResponse.body();
    }
    
    /**
     * Sends a POST request to the MediaWiki API with rate limit retry handling.
     *
     * @param params The parameters for the API request.
     * @return The response from the API.
     * @throws IOException If an error occurs during the request.
     * @throws InterruptedException If the request is interrupted.
     */
    private String sendPostRequest(Map<String, String> params) throws IOException, InterruptedException {
        return sendPostRequest(params, 0);
    }

    /**
     * Sends a POST request to the MediaWiki API with retry logic for rate limits.
     *
     * @param params The parameters for the API request.
     * @param retryCount The current retry attempt count.
     * @return The response from the API.
     * @throws IOException If an error occurs during the request.
     * @throws InterruptedException If the request is interrupted.
     */
    private String sendPostRequest(Map<String, String> params, int retryCount) throws IOException, InterruptedException {
        String queryString = buildQueryString(params);
        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(apiUrl))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString(queryString, StandardCharsets.UTF_8))
                .build();
        
        HttpResponse<String> httpResponse = httpClient.send(httpRequest, BodyHandlers.ofString(StandardCharsets.UTF_8));
        
        // Handle rate limiting (HTTP 429 Too Many Requests)
        if (httpResponse.statusCode() == 429) {
            if (retryCount >= MAX_RETRIES) {
                System.err.println("Rate limit exceeded after " + MAX_RETRIES + " retries. Please wait before trying again.");
                return null;
            }
            
            // Parse Retry-After header if present, default to 5 seconds
            long retryAfter = DEFAULT_RETRY_AFTER_SECONDS;
            String retryAfterHeader = httpResponse.headers().firstValue("Retry-After").orElse(null);
            if (retryAfterHeader != null) {
                try {
                    retryAfter = Long.parseLong(retryAfterHeader);
                } catch (NumberFormatException e) {
                    // Keep default if parsing fails
                }
            }
            
            System.out.println("Rate limit hit (HTTP 429). Retrying after " + retryAfter + " seconds...");
            Thread.sleep(retryAfter * 1000);
            return sendPostRequest(params, retryCount + 1);
        }
        
        return httpResponse.body();
    }
    
    /**
     * Builds a query string from a map of parameters.
     *
     * @param params The parameters to include in the query string.
     * @return The encoded query string.
     */
    private String buildQueryString(Map<String, String> params) {
        StringBuilder queryString = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (queryString.length() > 0) {
                queryString.append("&");
            }
            queryString.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8));
            queryString.append("=");
            queryString.append(URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8));
        }
        return queryString.toString();
    }
    
    /**
     * Extracts a token from the API response.
     *
     * @param response The API response.
     * @param tokenType The type of token to extract (e.g., "logintoken", "csrftoken").
     * @return The extracted token, or null if not found.
     */
    private String extractToken(String response, String tokenType) {
        try {
            // Check if response is a plain text error (not JSON)
            if (!response.trim().startsWith("{")) {
                System.err.println("API Error: " + response.trim());
                return null;
            }
            
            JsonNode root = objectMapper.readTree(response);
            
            // Check for errors in the response
            if (root.has("error")) {
                System.err.println("API Error: " + root.path("error").path("info").asText());
                return null;
            }
            
            JsonNode query = root.path("query");
            JsonNode tokens = query.path("tokens");
            return tokens.path(tokenType).asText();
        } catch (Exception e) {
            System.err.println("Error parsing token from response: " + e.getMessage());
            System.err.println("Response: " + response);
            return null;
        }
    }
    
    /**
     * Queries the members of a category from the MediaWiki site.
     *
     * @param categoryName The name of the category to query.
     * @return A list of page titles in the category, or null if the category does not exist or an error occurs.
     * @throws IOException If an error occurs during the query process.
     * @throws InterruptedException If the query process is interrupted.
     */
    public String[] queryCategory(String categoryName) throws IOException, InterruptedException {
        Map<String, String> params = Map.of(
            "action", "query",
            "list", "categorymembers",
            "cmtitle", "Category:" + categoryName,
            "cmlimit", "500",
            "format", "json"
        );
        String response = sendGetRequest(params);
        
        // Parse the category members from the response
        return extractCategoryMembers(response);
    }
    
    /**
     * Extracts the page content from the API response.
     *
     * @param response The API response.
     * @return The extracted page content, or null if not found.
     */
    private String extractPageContent(String response) {
        try {
            // Check if response is a plain text error (not JSON)
            if (!response.trim().startsWith("{")) {
                System.err.println("API Error: " + response.trim());
                return null;
            }
            
            JsonNode root = objectMapper.readTree(response);
            
            // Check for errors in the response
            if (root.has("error")) {
                System.err.println("API Error: " + root.path("error").path("info").asText());
                return null;
            }
            
            JsonNode query = root.path("query");
            JsonNode pages = query.path("pages");
            
            // Get the first page
            JsonNode page = pages.elements().next();
            
            // Check if the page exists
            if (page.has("missing")) {
                System.err.println("Page does not exist.");
                return null;
            }
            
            JsonNode revisions = page.path("revisions");
            
            // Get the first revision
            JsonNode revision = revisions.elements().next();
            return revision.path("*").asText();
        } catch (Exception e) {
            System.err.println("Error parsing page content from response: " + e.getMessage());
            return null;
        }
    }
    
    /**
     * Extracts the category members from the API response.
     *
     * @param response The API response.
     * @return An array of page titles in the category, or null if not found.
     */
    private String[] extractCategoryMembers(String response) {
        try {
            JsonNode root = objectMapper.readTree(response);
            
            // Check for errors in the response
            if (root.has("error")) {
                System.err.println("API Error: " + root.path("error").path("info").asText());
                return null;
            }
            
            JsonNode query = root.path("query");
            JsonNode categoryMembers = query.path("categorymembers");
            
            // Collect the page titles
            java.util.List<String> pageTitles = new java.util.ArrayList<>();
            for (JsonNode member : categoryMembers) {
                pageTitles.add(member.path("title").asText());
            }
            
            return pageTitles.toArray(new String[0]);
        } catch (Exception e) {
            System.err.println("Error parsing category members from response: " + e.getMessage());
            System.err.println("Response: " + response);
            return null;
        }
    }
    
    /**
     * Searches for pages containing the specified text.
     *
     * @param searchText The text to search for.
     * @return An array of page titles that match the search, or null if an error occurs.
     * @throws IOException If an error occurs during the search process.
     * @throws InterruptedException If the search process is interrupted.
     */
    public String[] searchPages(String searchText) throws IOException, InterruptedException {
        Map<String, String> params = Map.of(
            "action", "query",
            "list", "search",
            "srsearch", searchText,
            "srlimit", "500",
            "format", "json"
        );
        String response = sendGetRequest(params);
        
        // Parse the search results from the response
        return extractSearchResults(response);
    }
    
    /**
     * Extracts search results from the API response.
     *
     * @param response The API response.
     * @return An array of page titles that match the search, or null if not found.
     */
    private String[] extractSearchResults(String response) {
        try {
            // Check if response is a plain text error (not JSON)
            if (!response.trim().startsWith("{")) {
                System.err.println("API Error: " + response.trim());
                return null;
            }
            
            JsonNode root = objectMapper.readTree(response);
            
            // Check for errors in the response
            if (root.has("error")) {
                System.err.println("API Error: " + root.path("error").path("info").asText());
                return null;
            }
            
            JsonNode query = root.path("query");
            JsonNode searchResults = query.path("search");
            
            // Collect the page titles
            java.util.List<String> pageTitles = new java.util.ArrayList<>();
            for (JsonNode result : searchResults) {
                pageTitles.add(result.path("title").asText());
            }
            
            return pageTitles.toArray(new String[0]);
        } catch (Exception e) {
            System.err.println("Error parsing search results from response: " + e.getMessage());
            System.err.println("Response: " + response);
            return null;
        }
    }
    
    /**
     * Uploads a file to the MediaWiki site.
     *
     * @param filePath The path to the file to upload.
     * @param targetFilename The target filename on the wiki (including file extension).
     * @param comment The upload comment/summary (optional, can be null).
     * @return true if the upload was successful, false otherwise.
     * @throws IOException If an error occurs during the upload process.
     * @throws InterruptedException If the upload process is interrupted.
     */
    public boolean uploadFile(String filePath, String targetFilename, String comment) throws IOException, InterruptedException {
        // Step 1: Get an edit token (CSRF token) for the upload
        Map<String, String> params = Map.of(
            "action", "query",
            "meta", "tokens",
            "type", "csrf",
            "format", "json"
        );
        String response = sendGetRequest(params);
        
        // Parse the token from the response
        String csrfToken = extractToken(response, "csrftoken");
        
        if (csrfToken == null) {
            System.err.println("Failed to retrieve CSRF token for upload.");
            return false;
        }
        
        // Step 2: Read the file content
        Path path = Path.of(filePath);
        byte[] fileContent = Files.readAllBytes(path);
        String fileName = path.getFileName().toString();
        
        // Step 3: Build multipart form data for file upload
        String boundary = "----WebKitFormBoundary" + System.currentTimeMillis();
        
        // Build the multipart request body
        StringBuilder requestBody = new StringBuilder();
        
        // Add action parameter
        requestBody.append("--").append(boundary).append("\r\n");
        requestBody.append("Content-Disposition: form-data; name=\"action\"\r\n\r\n");
        requestBody.append("upload\r\n");
        
        // Add format parameter
        requestBody.append("--").append(boundary).append("\r\n");
        requestBody.append("Content-Disposition: form-data; name=\"format\"\r\n\r\n");
        requestBody.append("json\r\n");
        
        // Add token parameter
        requestBody.append("--").append(boundary).append("\r\n");
        requestBody.append("Content-Disposition: form-data; name=\"token\"\r\n\r\n");
        requestBody.append(csrfToken).append("\r\n");
        
        // Add filename parameter
        requestBody.append("--").append(boundary).append("\r\n");
        requestBody.append("Content-Disposition: form-data; name=\"filename\"\r\n\r\n");
        requestBody.append(targetFilename).append("\r\n");
        
        // Add comment parameter if provided
        if (comment != null && !comment.isEmpty()) {
            requestBody.append("--").append(boundary).append("\r\n");
            requestBody.append("Content-Disposition: form-data; name=\"comment\"\r\n\r\n");
            requestBody.append(comment).append("\r\n");
        }
        
        // Add file content
        requestBody.append("--").append(boundary).append("\r\n");
        requestBody.append("Content-Disposition: form-data; name=\"file\"; filename=\"").append(targetFilename).append("\"\r\n");
        requestBody.append("Content-Type: application/octet-stream\r\n\r\n");
        
        // Convert the string builder to byte array and append file content
        byte[] headerBytes = requestBody.toString().getBytes(StandardCharsets.UTF_8);
        byte[] footerBytes = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        
        // Combine all parts
        byte[] combined = new byte[headerBytes.length + fileContent.length + footerBytes.length];
        System.arraycopy(headerBytes, 0, combined, 0, headerBytes.length);
        System.arraycopy(fileContent, 0, combined, headerBytes.length, fileContent.length);
        System.arraycopy(footerBytes, 0, combined, headerBytes.length + fileContent.length, footerBytes.length);
        
        // Step 4: Send the multipart POST request
        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(apiUrl))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(BodyPublishers.ofByteArray(combined))
                .build();
        
        HttpResponse<String> httpResponse = httpClient.send(httpRequest, BodyHandlers.ofString(StandardCharsets.UTF_8));
        String uploadResponse = httpResponse.body();
        
        // Check if the upload was successful
        return isUploadSuccess(uploadResponse);
    }
    
    /**
     * Checks if the upload API response indicates a successful operation.
     *
     * @param response The API response.
     * @return true if the upload was successful, false otherwise.
     */
    private boolean isUploadSuccess(String response) {
        try {
            JsonNode root = objectMapper.readTree(response);
            
            // Check for upload success
            JsonNode uploadResult = root.path("upload").path("result");
            if (uploadResult.isTextual() && "Success".equals(uploadResult.asText())) {
                return true;
            }
            
            // Check for errors
            if (root.has("error")) {
                System.err.println("API Error: " + root.path("error").path("info").asText());
                return false;
            }
            
            // Check for upload-specific warnings
            if (root.has("warnings")) {
                System.err.println("Upload warnings: " + root.path("warnings").toString());
            }
            
            return false;
        } catch (Exception e) {
            System.err.println("Error checking upload success status: " + e.getMessage());
            System.err.println("Response: " + response);
            return false;
        }
    }
    
    /**
     * Checks if the API response indicates a successful operation.
     *
     * @param response The API response.
     * @return true if the operation was successful, false otherwise.
     */
    private boolean isSuccess(String response) {
        try {
            JsonNode root = objectMapper.readTree(response);
            
            // Check for login success
            JsonNode loginResult = root.path("login").path("result");
            if (loginResult.isTextual() && "Success".equals(loginResult.asText())) {
                return true;
            }
            
            // Check for edit success
            JsonNode editResult = root.path("edit").path("result");
            if (editResult.isTextual() && "Success".equals(editResult.asText())) {
                return true;
            }
            
            // Check for errors
            if (root.has("error")) {
                System.err.println("API Error: " + root.path("error").path("info").asText());
                return false;
            }
            
            return false;
        } catch (Exception e) {
            System.err.println("Error checking success status: " + e.getMessage());
            System.err.println("Response: " + response);
            return false;
        }
    }
}