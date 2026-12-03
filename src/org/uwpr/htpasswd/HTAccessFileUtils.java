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
import java.io.UnsupportedEncodingException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author Mike
 *
 */
public class HTAccessFileUtils {

	private static final Logger log = LogManager.getLogger(HTAccessFileUtils.class);

	/** Session attribute that includes/warnings.jsp displays. */
	public static final String WARNING_ATTRIBUTE = "htaccessWarning";

	/** Session attribute that includes/warnings.jsp displays, listing data links no .htaccess file is written for. */
	public static final String LINK_WARNING_ATTRIBUTE = "htaccessLinkWarning";

	private static final String DATA_SERVER = "proteomicsresource.washington.edu";

	private static final String DATA_ROOT = "/net/pr/vol1";

	/** A link to a data folder on this server, with or without a scheme or a host, and with any number of slashes
	 * before net/pr/vol1. The scheme and host match in any case, the path only in lower case. */
	private static final Pattern DATA_LINK = Pattern.compile(
			"^(?:(?:(?i:(https?)):)?//(?i:" + Pattern.quote( DATA_SERVER ) + "))?/+(net/pr/vol1(?:/.*)?)$" );

	// private constructor
	private HTAccessFileUtils() { }
	
	/**
	 * Removes the htaccess file in for the given URL (which must be a URL pointing to a local path)
	 * @param url
	 * @throws Exception
	 */
	public void removeHTAccessFile( URL url ) throws Exception {
		if (!isLocalDataFolder( url ))
			throw new Exception( "Only know how to remove htaccess files under " + DATA_ROOT + " on " + DATA_SERVER );

		this.removeHTAccessFile( getLocalPath( url ) );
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
	
	
	/** The outcome of refreshAllHTAccessFiles. */
	public static class RefreshResult {
		/** Directories whose .htaccess file could not be written. Each failure is logged. */
		public final List<String> failedDirectories = new ArrayList<>();
		/** Links to a data folder on this server whose file or folder no longer exists, or that are not in the
		 * form normalizeDataLink writes. No .htaccess file is written for them. */
		public final List<String> unusableLinks = new ArrayList<>();
	}

	/**
	 * Writes/replaces .htaccess files for all external data links associated with this project.
	 * Links that are not data folders on this server are skipped.
	 * @param project
	 * @throws Exception if the project's data links cannot be read
	 */
	public RefreshResult refreshAllHTAccessFiles( Project project ) throws Exception {

		if (project == null)
			throw new Exception( "project is null." );

		RefreshResult result = new RefreshResult();
		for ( DataURI uri : DataURISearcher.getInstance().searchByProject( project ) ) {

			URL url = toLocalDataFolderURL( uri.getUri() );
			if (url == null) {
				// A stored link in an older form is left as is, but no .htaccess file is written for it.
				if (toLocalDataFolderURL( normalizeDataLink( uri.getUri() ) ) != null) {
					log.warn( "Data link for project " + project.getID() + " is not in the expected form: " + uri.getUri() );
					result.unusableLinks.add( uri.getUri().trim() );
				}
				continue;
			}

			File directory = getDirectory( getLocalPath( url ) );
			if (directory == null) {
				log.warn( "Data folder for project " + project.getID() + " no longer exists: " + getLocalPath( url ) );
				result.unusableLinks.add( uri.getUri().trim() );
				continue;
			}

			try {
				writeHTAccessFile( project, url );
			} catch (Exception e) {
				log.error( "Error writing the .htaccess file for project " + project.getID() + " in " + directory, e );
				result.failedDirectories.add( directory.toString() );
			}
		}

		return result;
	}

	/**
	 * Trims the link, and rewrites a link to a data folder on this server that has extra slashes after the host,
	 * no scheme, no host, or a scheme or host not in lower case as https://proteomicsresource.washington.edu/net/pr/vol1/...
	 * @return the rewritten link, the trimmed link if it is not to a data folder on this server, or null for null
	 */
	public static String normalizeDataLink( String uri ) {
		if (uri == null)
			return null;
		String trimmed = uri.trim();
		Matcher matcher = DATA_LINK.matcher( trimmed );
		if (!matcher.matches())
			return trimmed;
		String scheme = matcher.group( 1 ) != null ? matcher.group( 1 ).toLowerCase() : "https";
		return scheme + "://" + DATA_SERVER + "/" + matcher.group( 2 );
	}

	/**
	 * @return the path of a link to a data folder on this server whose file or folder does not exist, or null if
	 * the file or folder exists or the link is not to a data folder on this server
	 */
	public static String getMissingDataPath( String uri ) {
		URL url = toLocalDataFolderURL( uri );
		if (url == null || getDirectory( getLocalPath( url ) ) != null)
			return null;
		return getLocalPath( url );
	}

	/**
	 * Writes the .htaccess file for one data link. Links that are not data folders on this server are skipped.
	 * @return the directory whose .htaccess file could not be written, or null. A failure is logged.
	 */
	public String writeHTAccessFileForDataLink( Project project, String uri ) {
		URL url = toLocalDataFolderURL( uri );
		if (url == null)
			return null;

		try {
			writeHTAccessFile( project, url );
			return null;
		} catch (Exception e) {
			log.error( "Error writing the .htaccess file for project " + project.getID() + " in " + getLocalPath( url ), e );
			return getLocalPath( url );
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
				if (isLocalDataFolder( url ) && getDirectory( getLocalPath( url ) ) != null)
					return true;
			}
		}
		return false;
	}

	/**
	 * @return true if the URL points to a data folder on this server, the only place writeHTAccessFile can write
	 */
	public static boolean isLocalDataFolder( URL url ) {
		if (!url.getHost().equalsIgnoreCase( DATA_SERVER ))
			return false;
		String path = getLocalPath( url );
		return path.equals( DATA_ROOT ) || path.startsWith( DATA_ROOT + "/" );
	}

	/**
	 * @return the path of the URL with escapes such as %20 decoded. A + is kept, since it is not a space in a path.
	 * A path with an invalid escape is returned as is.
	 */
	static String getLocalPath( URL url ) {
		try {
			return URLDecoder.decode( url.getPath().replace( "+", "%2B" ), "UTF-8" );
		} catch (IllegalArgumentException | UnsupportedEncodingException e) {
			return url.getPath();
		}
	}

	/**
	 * @return the URL of a link to a data folder on this server, or null for any other link
	 */
	private static URL toLocalDataFolderURL( String uri ) {
		if (uri == null)
			return null;
		try {
			URL url = new URL( uri );
			return isLocalDataFolder( url ) ? url : null;
		} catch (MalformedURLException e) {
			return null;
		}
	}

	/**
	 * Write the .htaccess file out for the supplied URL, providing access to all researchers in the
	 * supplied project
	 * @param project
	 * @param url
	 * @throws Exception
	 */
	public void writeHTAccessFile( Project project, URL url ) throws Exception {

		if (!isLocalDataFolder( url ))
			throw new Exception( "Only know how to write htaccess files under " + DATA_ROOT + " on " + DATA_SERVER
					+ "\n  This one is: " + url );

		this.writeHTAccessFile( project, getLocalPath( url ) );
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
		
		// A missing path must not fall back to its parent, which would restrict access to the whole parent folder.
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
	 * @return the path itself if it is a directory, the parent directory if it is a file, or null if the path does
	 * not exist
	 */
	static File getDirectory( String path ) {
		File file = new File( path );
		if (file.isDirectory())
			return file;
		if (file.isFile())
			return file.getParentFile();
		return null;
	}
}
