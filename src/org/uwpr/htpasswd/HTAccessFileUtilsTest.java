package org.uwpr.htpasswd;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import junit.framework.TestCase;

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
	 * Most data links point at a file such as interact.shtml. When that file is deleted or regenerated, the folder
	 * holding it must still get its .htaccess file refreshed.
	 */
	public void testGetDirectoryReturnsTheParentOfAMissingFile() {
		assertEquals( "A link to a missing file must use the folder that held the file", parent.toFile(),
				HTAccessFileUtils.getDirectory( parent.resolve( "interact.shtml" ).toString() ) );
	}

	public void testGetDirectoryReturnsNullForAMissingFolderWithATrailingSlash() {
		assertNull( "A link ending in a slash names a folder, so a missing one must not resolve to its parent",
				HTAccessFileUtils.getDirectory( parent.resolve( "run.2" ) + "/" ) );
	}

	public void testGetDirectoryReturnsNullForAMissingFileInAMissingFolder() {
		assertNull( "A missing file must not resolve to a folder that does not exist either",
				HTAccessFileUtils.getDirectory( parent.resolve( "does_not_exist" ).resolve( "interact.shtml" ).toString() ) );
	}
}
