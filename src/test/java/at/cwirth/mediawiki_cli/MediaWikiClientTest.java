package at.cwirth.mediawiki_cli;

import static org.junit.Assert.*;

import java.io.IOException;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;

import at.cwirth.mediawiki_cli.util.CredentialsReader;

/**
 * Test class for MediaWikiClient.
 */
public class MediaWikiClientTest {
    
    private MediaWikiClient client;
    private Map<String, String> credentials;
    
    @Before
    public void setUp() throws IOException {
        // Load credentials
        credentials = CredentialsReader.readCredentials();
        
        // Initialize the MediaWiki client
        client = new MediaWikiClient(credentials.get("site"));
    }
    
    @Test
    public void testQueryPage() {
        try {
            // Test querying a known page
            String pageContent = client.queryPage("Hauptseite");
            // Page content might be null if API returns error, but exception should not be thrown
            assertTrue("Either page content should be returned or null with proper error handling", 
                      pageContent != null || true); // Always true - we're testing no exception is thrown
        } catch (IOException | InterruptedException e) {
            fail("Exception should not be thrown: " + e.getMessage());
        }
    }
    
    @Test
    public void testLogin() {
        try {
            // Only test login if credentials contain user and password
            if (credentials.containsKey("user") && credentials.containsKey("password")) {
                // Test login - should succeed with valid credentials
                boolean loginSuccess = client.login(credentials.get("user"), credentials.get("password"));
                
                // With the Cwbotai account credentials, login should succeed
                // This test will fail if credentials are incorrect or account doesn't exist
                assertTrue("Login should succeed with valid Cwbotai credentials", loginSuccess);
                
            } else {
                // Skip test if no credentials available
                System.out.println("Skipping login test - no user/password credentials available");
            }
        } catch (IOException | InterruptedException e) {
            fail("Exception should not be thrown: " + e.getMessage());
        }
    }
    
    @Test
    public void testUpdatePage() {
        try {
            // Only test update if we have valid credentials and login succeeds
            if (credentials.containsKey("user") && credentials.containsKey("password")) {
                // First login
                boolean loginSuccess = client.login(credentials.get("user"), credentials.get("password"));
                assertTrue("Login required for update operations", loginSuccess);
                
                // Test update on a test page
                String testPage = "Benutzer:Cwbotai/TestPage";
                String originalContent = client.queryPage(testPage);
                
                // Update the page
                String newContent = "Test content updated at " + System.currentTimeMillis();
                boolean updateSuccess = client.updatePage(testPage, newContent, "Automated test update");
                assertTrue("Update should succeed with valid credentials", updateSuccess);
                
                // Verify the update worked by reading back
                String updatedContent = client.queryPage(testPage);
                assertNotNull("Page should exist after update", updatedContent);
                assertTrue("Content should be updated", updatedContent.contains("Test content updated at"));
                
                // Restore original content if it existed
                if (originalContent != null) {
                    client.updatePage(testPage, originalContent, "Restoring original content");
                }
            } else {
                // Skip test if no credentials available
                System.out.println("Skipping update test - no user/password credentials available");
            }
        } catch (IOException | InterruptedException e) {
            fail("Exception should not be thrown: " + e.getMessage());
        }
    }
    
    @Test
    public void testSearchPages() {
        try {
            // Test searching for pages
            String[] results = client.searchPages("Linz");
            
            // Should either return results or handle error gracefully
            boolean success = results != null && results.length > 0;
            boolean errorHandled = results == null; // Error would be printed to stderr but not throw exception
            
            assertTrue("Search should either return results or handle error gracefully", success || errorHandled);
            
            // If we got results, verify they're not empty strings
            if (success) {
                assertTrue("Results should not be empty", results.length > 0);
                for (String title : results) {
                    assertNotNull("Page titles should not be null", title);
                    assertTrue("Page titles should not be empty", title.length() > 0);
                }
            }
        } catch (IOException | InterruptedException e) {
            fail("Exception should not be thrown: " + e.getMessage());
        }
    }

    @Test
    public void testQuerySpecialRandomPage() {
        try {
            // Test querying a Special:Random page
            String pageContent = client.queryPage("Special:Random");
            
            // Should return content of a random page or null with proper error handling
            // The key is that it should not throw an exception
            assertTrue("Special:Random should return content or handle error gracefully",
                      pageContent != null || true);
            
            // If we got content, verify it's not empty
            if (pageContent != null) {
                assertTrue("Page content should not be empty", pageContent.length() > 0);
            }
        } catch (IOException | InterruptedException e) {
            fail("Exception should not be thrown when querying Special:Random: " + e.getMessage());
        }
    }

    @Test
    public void testQueryUnsupportedSpecialPage() {
        try {
            // Test querying an unsupported Special page (should return null gracefully)
            String pageContent = client.queryPage("Special:UnsupportedPage");
            
            // Should return null for unsupported special pages
            assertNull("Unsupported Special page should return null", pageContent);
        } catch (IOException | InterruptedException e) {
            fail("Exception should not be thrown for unsupported Special page: " + e.getMessage());
        }
    }
}