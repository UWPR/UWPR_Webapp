/**
 * 
 */
package org.uwpr.htpasswd;

import org.apache.commons.lang.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.uwpr.data.DataURI;
import org.uwpr.data.DataURISearcher;
import org.yeastrc.project.Project;
import org.yeastrc.project.Researcher;
import org.yeastrc.www.user.User;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * @author Mike
 *
 */
public class HTAccessFileUtils {

	private static final Logger log = LogManager.getLogger(HTAccessFileUtils.class);

	/** Session attribute that includes/warnings.jsp displays. */
	public static final String WARNING_ATTRIBUTE = "htaccessWarning";

	// private constructor
	private HTAccessFileUtils() { }
	
	/**
	 * Removes the htaccess file in for the given URL (which must be a URL pointing to a local path)
	 * @param url
	 * @throws Exception
	 */
	public void removeHTAccessFile( URL url ) throws Exception {
		if (!url.getHost().equals( "proteomicsresource.washington.edu" ) )
			throw new Exception( "Only know how to write out htaccess files for proteomicsresource.washington.edu." );
		
		if (!url.getPath().startsWith( "/net/pr/vol1" ) )
			throw new Exception( "Only know about URL paths that start with \"/net/pr/vol1\"" );
		
		
		this.removeHTAccessFile( url.getPath() );
	}
	
	/**
	 * Removes the htaccess file in the given directory
	 * @param directory
	 * @throws Exception
	 */
	public void removeHTAccessFile( String directory ) throws Exception {
		
		// make sure we're working with the directory
		File file = new File( directory );
		if (!file.isDirectory())
			file = file.getParentFile();	
		
		File htaccess = new File( file, ".htaccess" );
		htaccess.delete();
	}
	
	/**
	 * Get an instance of this class
	 * @return
	 */
	public static HTAccessFileUtils getInstance() {
		return new HTAccessFileUtils();
	}
	
	
	/**
	 * Writes/replaces .htaccess files for all external data links associated with this project.
	 * Links that are not data folders on this server, and folders that no longer exist, are skipped.
	 * @param project
	 * @return the directories whose .htaccess file could not be written. Each failure is logged.
	 * @throws Exception if the project's data links cannot be read
	 */
	public List<String> refreshAllHTAccessFiles( Project project ) throws Exception {

		if (project == null)
			throw new Exception( "project is null." );

		List<String> failedDirectories = new ArrayList<>();
		for ( DataURI uri : DataURISearcher.getInstance().searchByProject( project ) ) {

			URL url;
			try {
				url = new URL( uri.getUri() );
			} catch (MalformedURLException e) {
				continue;
			}
			if (!isLocalDataFolder( url ))
				continue;

			File directory = getDirectory( url.getPath() );
			if (directory == null) {
				log.warn( "Data folder for project " + project.getID() + " no longer exists: " + url.getPath() );
				continue;
			}

			try {
				writeHTAccessFile( project, url );
			} catch (Exception e) {
				log.error( "Error writing the .htaccess file for project " + project.getID() + " in " + directory, e );
				failedDirectories.add( directory.toString() );
			}
		}

		return failedDirectories;
	}

	/**
	 * Writes the .htaccess file for one data link. Links that are not data folders on this server are skipped.
	 * @return the directory whose .htaccess file could not be written, or null. A failure is logged.
	 */
	public String writeHTAccessFileForDataLink( Project project, String uri ) {
		URL url;
		try {
			url = new URL( uri );
		} catch (MalformedURLException e) {
			return null;
		}
		if (!isLocalDataFolder( url ))
			return null;

		try {
			writeHTAccessFile( project, url );
			return null;
		} catch (Exception e) {
			log.error( "Error writing the .htaccess file for project " + project.getID() + " in " + url.getPath(), e );
			return url.getPath();
		}
	}

	/**
	 * @return true if the user is on a project with a data link to an existing data folder on this server,
	 * which refreshAllHTAccessFiles would write a .htaccess file for
	 * @throws Exception if the user's projects or their data links cannot be read
	 */
	public static boolean hasLocalDataFolder( User user ) throws Exception {
		for ( Project project : user.getProjects() ) {
			for ( DataURI uri : DataURISearcher.getInstance().searchByProject( project ) ) {
				URL url;
				try {
					url = new URL( uri.getUri() );
				} catch (MalformedURLException e) {
					continue;
				}
				if (isLocalDataFolder( url ) && getDirectory( url.getPath() ) != null)
					return true;
			}
		}
		return false;
	}

	/**
	 * @return true if the URL points to a data folder on this server, the only place writeHTAccessFile can write
	 */
	public static boolean isLocalDataFolder( URL url ) {
		return url.getHost().equals( "proteomicsresource.washington.edu" ) && url.getPath().startsWith( "/net/pr/vol1" );
	}

	/**
	 * @return the warning to display when .htaccess files could not be written in the given directories
	 */
	public static String failedDirectoriesWarning( List<String> failedDirectories ) {
		return "Access could not be updated for " + String.join( ", ", failedDirectories ) + ". The project's"
				+ " researchers may not be able to open these data folders. Please contact UWPR staff.";
	}

	/**
	 * Write the .htaccess file out for the supplied URL, providing access to all researchers in the
	 * supplied project
	 * @param project
	 * @param url
	 * @throws Exception
	 */
	public void writeHTAccessFile( Project project, URL url ) throws Exception {
		
		if (!url.getHost().equals( "proteomicsresource.washington.edu" ) )
			throw new Exception( "Only know how to write out htaccess files for proteomicsresource.washington.edu." );
		
		if (!url.getPath().startsWith( "/net/pr/vol1" ) )
			throw new Exception( "Only know about URL paths that start with \"/net/pr/vol1\"\n  This one is: " + url.getPath() );
		
		this.writeHTAccessFile( project, url.getPath() );
	}
	
	/**
	 * Write the .htaccess file out to the supplied directory, allowing all the researchers on the
	 * supplied project access to the directory  Will replace any current .htaccess file there
	 * @param project
	 * @param directory
	 * @throws Exception
	 */
	public void writeHTAccessFile( Project project, String directory ) throws Exception {
		
		if (directory == null)
			throw new Exception( "got a null directory" );
		
		if (directory.length() < 1)
			throw new Exception( "got an empty directory" );
		
		/*
		 * Format of .htaccess file:
		 * AuthUserFile /home/cc_test/public_html/.htpasswd
		 * AuthName ByPassword
		 * AuthType Basic
		 *
		 * require user john peter ben
		 */
		
		// A missing folder must not fall back to its parent, which would restrict access to the whole parent folder.
		File file = getDirectory( directory );
		if (file == null)
			throw new IOException( "Data folder does not exist: " + directory );

		File htaccess = new File( file, ".htaccess" );
		if (htaccess.exists() && !htaccess.delete())
			throw new IOException( "Could not delete " + htaccess );

		try(FileWriter fw = new FileWriter( htaccess )) {
			fw.write("AuthType Basic\n");
			fw.write("AuthName \"UWPR Data Server\"\n");
			fw.write("AuthUserFile " + HTPasswdUtils.PASSWORD_FILE + "\n");

			Collection<String> usernames = new HashSet<String>();
			try {
				User user = new User();
				user.load(project.getPI().getID());
				usernames.add(user.getUsername());
				user = null;
		} catch (Exception e ) { ; }

        for(Researcher researcher: project.getResearchers())
        {
            try
            {
					User user = new User();
					user.load(researcher.getID());
					usernames.add(user.getUsername());
            } catch (Exception ignored ) { ; }
			}

			usernames.add("engj");
			usernames.add("priska");
			usernames.add("mriffle");
			usernames.add("vsharma");
			usernames.add("hoopmann");

			if (usernames.size() > 0)
				fw.write("require user " + StringUtils.join(usernames.iterator(), " ") + "\n");
			else
				fw.write("require user no_one_in_project\n");
		}

		if(htaccess.exists())
		{
			try {
				// Change the permissions
				Set<PosixFilePermission> perms = PosixFilePermissions.fromString("rw-rw-r--");
				Files.setPosixFilePermissions(htaccess.toPath(), perms);
			}
			catch(Exception e)
			{
				log.error("Error changing permissions on .htaccess file: " + htaccess.toString(), e);
			}
		}
	}

	/**
	 * A missing path whose last part has a file extension is taken to be a deleted file, so its parent directory
	 * is returned if that exists. Any other missing path returns null.
	 * @return the path itself if it is a directory, the parent directory if it is a file, or null otherwise
	 */
	static File getDirectory( String path ) {
		File file = new File( path );
		if (file.isDirectory())
			return file;
		if (file.isFile())
			return file.getParentFile();
		if (!path.endsWith( "/" ) && hasFileExtension( file.getName() )) {
			File parent = file.getParentFile();
			if (parent != null && parent.isDirectory())
				return parent;
		}
		return null;
	}

	private static boolean hasFileExtension( String name ) {
		int dot = name.lastIndexOf( '.' );
		return dot > 0 && dot < name.length() - 1;
	}
}
