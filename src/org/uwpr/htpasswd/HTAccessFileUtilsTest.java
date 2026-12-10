package org.uwpr.htpasswd;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import junit.framework.TestCase;

import org.yeastrc.project.BilledProject;
import org.yeastrc.project.Project;
import org.yeastrc.project.Researcher;
import org.yeastrc.www.user.Groups;

public class HTAccessFileUtilsTest extends TestCase {

	private Path parent;

	@Override
	protected void setUp() throws IOException {
		parent = Files.createTempDirectory( "htaccesstest" );
	}

	@Override
	protected void tearDown() throws IOException {
		Files.deleteIfExists( parent.resolve( ".htaccess" ) );
		Files.deleteIfExists( parent.resolve( "data.raw" ) );
		Files.deleteIfExists( parent );
	}

	/**
	 * A data link to a folder that does not exist, such as a mistyped path, used to write the .htaccess file into
	 * the parent folder, restricting access to everything in it.
	 */
	public void testWriteHTAccessFileDoesNotWriteToTheParentOfAMissingFolder() {
		String missing = parent.resolve( "does_not_exist" ).toString();
		Exception thrown = null;
		try {
			HTAccessFileUtils.getInstance().writeHTAccessFile( null, missing );
		} catch (Exception e) {
			thrown = e;
		}
		assertFalse( "No .htaccess file may be written to the parent of a missing folder",
				Files.exists( parent.resolve( ".htaccess" ) ) );
		assertNotNull( "writeHTAccessFile must throw for a folder that does not exist", thrown );
		assertTrue( "The message must name the missing folder: " + thrown.getMessage(), thrown.getMessage().contains( missing ) );
	}

	public void testReplaceFileReplacesTheWholeOfALongerFile() throws IOException {
		Path htaccess = parent.resolve( ".htaccess" );
		Files.write( htaccess, "require user alice bob carol\n".getBytes( StandardCharsets.US_ASCII ) );
		HTAccessFileUtils.replaceFile( htaccess.toFile(), "require user alice\n" );
		assertEquals( "The new content must replace all of the old content", "require user alice\n",
				new String( Files.readAllBytes( htaccess ), StandardCharsets.US_ASCII ) );
	}

	/**
	 * Writing over the file needs write permission only on the file, and deleting it needs write permission on the
	 * folder. On Windows an open stream keeps the file from being deleted.
	 */
	public void testReplaceFileWritesOverAFileThatCannotBeDeleted() throws IOException {
		Path htaccess = parent.resolve( ".htaccess" );
		Files.write( htaccess, "require user alice bob carol\n".getBytes( StandardCharsets.US_ASCII ) );
		try (InputStream open = new FileInputStream( htaccess.toFile() )) {
			HTAccessFileUtils.replaceFile( htaccess.toFile(), "require user alice\n" );
		}
		assertEquals( "The new content must be written over a file that cannot be deleted", "require user alice\n",
				new String( Files.readAllBytes( htaccess ), StandardCharsets.US_ASCII ) );
	}

	public void testGetDirectoryReturnsADirectoryItself() {
		assertEquals( "An existing directory must be used as is", parent.toFile(), HTAccessFileUtils.getDirectory( parent.toString() ) );
	}

	public void testGetDirectoryReturnsTheParentOfAFile() throws IOException {
		File file = Files.createFile( parent.resolve( "data.raw" ) ).toFile();
		assertEquals( "A link to a file must use the folder holding the file", parent.toFile(),
				HTAccessFileUtils.getDirectory( file.toString() ) );
	}

	public void testGetDirectoryReturnsNullForAMissingPath() {
		assertNull( "A missing path must not resolve to any directory",
				HTAccessFileUtils.getDirectory( parent.resolve( "does_not_exist" ).toString() ) );
	}

	/**
	 * A missing folder named like a file, such as run.2, cannot be told apart from a deleted file. Resolving either
	 * to the parent would restrict access to everything in the parent folder.
	 */
	public void testGetDirectoryReturnsNullForAMissingPathWithAFileExtension() {
		assertNull( "A missing path with a file extension must not resolve to its parent",
				HTAccessFileUtils.getDirectory( parent.resolve( "run.2" ).toString() ) );
		assertNull( "A missing file must not resolve to its parent",
				HTAccessFileUtils.getDirectory( parent.resolve( "interact.shtml" ).toString() ) );
	}

	public void testNormalizeDataLinkRewritesOlderFormsOfADataLink() {
		String expected = "https://proteomicsresource.washington.edu/net/pr/vol1/ProteomicsResource/run/data.html";
		String[] links = {
				"  https://proteomicsresource.washington.edu/net/pr/vol1/ProteomicsResource/run/data.html ",
				"https://proteomicsresource.washington.edu//net/pr/vol1/ProteomicsResource/run/data.html",
				"//proteomicsresource.washington.edu/net/pr/vol1/ProteomicsResource/run/data.html",
				"/net/pr/vol1/ProteomicsResource/run/data.html",
				expected };
		for (String link : links)
			assertEquals( "The link must be rewritten as a full link to the data server: [" + link + "]", expected,
					HTAccessFileUtils.normalizeDataLink( link ) );
	}

	public void testNormalizeDataLinkKeepsHttp() {
		assertEquals( "The scheme of a full link must be kept",
				"http://proteomicsresource.washington.edu/net/pr/vol1/ProteomicsResource/run",
				HTAccessFileUtils.normalizeDataLink( "http://proteomicsresource.washington.edu//net/pr/vol1/ProteomicsResource/run" ) );
	}

	public void testNormalizeDataLinkOnlyTrimsOtherLinks() {
		assertEquals( "A link to another server must only be trimmed",
				"http://gabbro.gs.washington.edu/mascot/cgi/master_results.pl?file=../data/F001248.dat",
				HTAccessFileUtils.normalizeDataLink( " http://gabbro.gs.washington.edu/mascot/cgi/master_results.pl?file=../data/F001248.dat" ) );
		assertEquals( "A link outside /net/pr/vol1 must only be trimmed",
				"https://proteomicsresource.washington.edu/dist/hoofnagle",
				HTAccessFileUtils.normalizeDataLink( "https://proteomicsresource.washington.edu/dist/hoofnagle" ) );
		assertEquals( "A path that only starts like /net/pr/vol1 must not be rewritten", "/net/pr/vol10/run",
				HTAccessFileUtils.normalizeDataLink( "/net/pr/vol10/run" ) );
		assertNull( "null must stay null", HTAccessFileUtils.normalizeDataLink( null ) );
	}

	public void testGetMissingDataPathIgnoresOtherLinks() {
		assertNull( "A link that is not to a data folder on this server must not be checked",
				HTAccessFileUtils.getMissingDataPath( "https://proteomicsresource.washington.edu/dist/hoofnagle" ) );
		assertNull( "A link in an older form is not a data folder link until it is normalized",
				HTAccessFileUtils.getMissingDataPath( "/net/pr/vol1/does_not_exist" ) );
	}

	public void testGetMissingDataPathReturnsTheMissingPath() {
		String path = "/net/pr/vol1/htaccesstest_does_not_exist/run.2";
		assertEquals( "A data folder link whose path does not exist must return the path", path,
				HTAccessFileUtils.getMissingDataPath( "https://proteomicsresource.washington.edu" + path ) );
	}

	public void testGetMissingDataPathDecodesTheLink() {
		assertEquals( "%20 in a link must be checked as a space, and + kept as is",
				"/net/pr/vol1/htaccesstest_does_not_exist/My Run+2",
				HTAccessFileUtils.getMissingDataPath(
						"https://proteomicsresource.washington.edu/net/pr/vol1/htaccesstest_does_not_exist/My%20Run+2" ) );
		assertEquals( "A path with an invalid escape must be checked as entered",
				"/net/pr/vol1/htaccesstest_does_not_exist/100%run",
				HTAccessFileUtils.getMissingDataPath(
						"https://proteomicsresource.washington.edu/net/pr/vol1/htaccesstest_does_not_exist/100%run" ) );
	}

	public void testNormalizeDataLinkLowerCasesTheSchemeAndHost() {
		assertEquals( "The scheme and host must be written in lower case",
				"https://proteomicsresource.washington.edu/net/pr/vol1/ProteomicsResource/run",
				HTAccessFileUtils.normalizeDataLink( "HTTPS://ProteomicsResource.washington.edu/net/pr/vol1/ProteomicsResource/run" ) );
		assertEquals( "A path in another case must not be rewritten", "/NET/pr/vol1/run",
				HTAccessFileUtils.normalizeDataLink( "/NET/pr/vol1/run" ) );
	}

	public void testIsLocalDataFolderMatchesTheHostInAnyCase() throws Exception {
		assertTrue( "The host must match in any case", HTAccessFileUtils.isLocalDataFolder(
				new URL( "https://ProteomicsResource.washington.edu/net/pr/vol1/run" ) ) );
	}

	public void testIsLocalDataFolderRequiresThePathToBeUnderTheDataRoot() throws Exception {
		assertTrue( "The data root itself is a data folder", HTAccessFileUtils.isLocalDataFolder(
				new URL( "https://proteomicsresource.washington.edu/net/pr/vol1" ) ) );
		assertFalse( "A path that only starts like /net/pr/vol1 is not a data folder", HTAccessFileUtils.isLocalDataFolder(
				new URL( "https://proteomicsresource.washington.edu/net/pr/vol10/run" ) ) );
		assertNull( "A link outside /net/pr/vol1 must not be checked", HTAccessFileUtils.getMissingDataPath(
				"https://proteomicsresource.washington.edu/net/pr/vol10/htaccesstest_does_not_exist" ) );
	}

	/**
	 * Apache reads require user as a list of usernames separated by spaces. Each username is quoted so that
	 * "john smith" is read as one user, and not as the users john and smith.
	 */
	public void testGetRequireUserLineQuotesAUsernameWithASpace() {
		assertEquals( "Each username must be one quoted argument",
				"require user \"john smith\" \"jdoe\"\n",
				HTAccessFileUtils.getRequireUserLine( Arrays.asList( "john smith", "jdoe" ) ) );
	}

	/**
	 * A newline in a username starts a new line, which Apache reads as a separate directive. A username that cannot
	 * be quoted is left out.
	 */
	public void testGetRequireUserLineSkipsAUsernameThatCannotBeQuoted() {
		String line = HTAccessFileUtils.getRequireUserLine( Arrays.asList(
				"jdoe\nRequire all granted", "jdoe\tengj", "j\"doe", "j\\doe", "", null, "engj" ) );
		assertEquals( "A username with a control character, a double quote or a backslash must be left out",
				"require user \"engj\"\n", line );
	}

	public void testGetRequireUserLineAdmitsNoOneWhenEveryUsernameIsSkipped() {
		assertEquals( "A file with no usable username must still restrict the folder",
				"require user no_one_in_project\n",
				HTAccessFileUtils.getRequireUserLine( Arrays.asList( "jdoe\nRequire all granted" ) ) );
	}

	/**
	 * A database error while loading a project member throws, so the previous file is kept and the caller displays
	 * a warning. Outside Tomcat there is no database, so every load throws SQLException.
	 */
	public void testWriteHTAccessFileThrowsWhenThePICannotBeLoaded() throws IOException {
		Project project = new BilledProject();
		project.setPI( researcher( 1 ) );
		Exception e = assertWriteThrowsAndKeepsTheFile( project, Collections.singletonList( 5 ) );
		assertTrue( "The database error must reach the caller: " + e, e instanceof SQLException );
	}

	public void testWriteHTAccessFileThrowsWhenAResearcherCannotBeLoaded() throws IOException {
		Project project = new BilledProject();
		project.setResearchers( Collections.singletonList( researcher( 2 ) ) );
		Exception e = assertWriteThrowsAndKeepsTheFile( project, Collections.singletonList( 5 ) );
		assertTrue( "The database error must reach the caller: " + e, e instanceof SQLException );
	}

	/**
	 * The staff usernames are loaded from their researcher IDs, so a change to a staff username is applied when the
	 * files are refreshed.
	 */
	public void testWriteHTAccessFileThrowsWhenAStaffMemberCannotBeLoaded() throws IOException {
		Exception e = assertWriteThrowsAndKeepsTheFile( new BilledProject(), Collections.singletonList( 5 ) );
		assertTrue( "The staff member's database error must reach the caller: " + e, e instanceof SQLException );
	}

	/**
	 * The write throws when the HTAccess Staff group has no members, so a missing group, or groups that failed to
	 * load, cannot produce files that list no staff.
	 */
	public void testWriteHTAccessFileThrowsWhenTheStaffGroupHasNoMembers() throws IOException {
		Exception e = assertWriteThrowsAndKeepsTheFile( new BilledProject(), Collections.<Integer>emptyList() );
		assertTrue( "The message must name the group: " + e, e.getMessage().contains( Groups.HTACCESS_STAFF ) );
	}

	/**
	 * A staff member with no login, or with a username that cannot be quoted, is left out of the file. The check
	 * throws when that leaves no staff, so the files cannot be written without staff.
	 */
	public void testCheckStaffUsernamesThrowsWhenNoStaffUsernameCanBeListed() {
		for (List<String> staffUsernames : Arrays.asList( Collections.<String>emptyList(),
				Arrays.asList( "j\"doe", "j\\doe", "" ) )) {
			try {
				HTAccessFileUtils.checkStaffUsernames( staffUsernames );
				fail( "Staff usernames that cannot be listed must be refused: " + staffUsernames );
			} catch (IOException e) {
				assertTrue( "The message must name the group: " + e, e.getMessage().contains( Groups.HTACCESS_STAFF ) );
			}
		}
	}

	public void testCheckStaffUsernamesAcceptsOneUsernameThatCanBeListed() throws IOException {
		HTAccessFileUtils.checkStaffUsernames( Arrays.asList( "j\"doe", "engj" ) );
	}

	private static Researcher researcher( int id ) {
		Researcher researcher = new Researcher();
		researcher.setID( id );
		return researcher;
	}

	/**
	 * Writes the file over a previous one, and checks that the write throws and the previous file is kept.
	 * @return the exception the write threw
	 */
	private Exception assertWriteThrowsAndKeepsTheFile( Project project, List<Integer> staffIds ) throws IOException {
		Path htaccess = parent.resolve( ".htaccess" );
		Files.write( htaccess, "previous".getBytes( StandardCharsets.UTF_8 ) );
		Exception thrown = null;
		try {
			HTAccessFileUtils.getInstance().writeHTAccessFile( project, parent.toString(), staffIds );
		} catch (Exception e) {
			thrown = e;
		}
		assertNotNull( "writeHTAccessFile must throw", thrown );
		assertEquals( "The previous .htaccess file must be kept", "previous",
				new String( Files.readAllBytes( htaccess ), StandardCharsets.UTF_8 ) );
		return thrown;
	}
}
