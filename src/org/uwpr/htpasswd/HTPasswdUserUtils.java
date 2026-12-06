/**
 *
 */
package org.uwpr.htpasswd;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * @author Mike
 *
 */
public class HTPasswdUserUtils {

	/** Session attribute that includes/warnings.jsp displays. */
	public static final String WARNING_ATTRIBUTE = "htpasswdWarning";

	/** Seconds to wait for the htpasswd program before giving up on it. */
	private static final long TIMEOUT_SECONDS = 30;

	private final String program;
	private final String passwordFile;

	private HTPasswdUserUtils() {
		this( HTPasswdUtils.HTPASSWD_PROGRAM, HTPasswdUtils.PASSWORD_FILE );
	}

	HTPasswdUserUtils( String program, String passwordFile ) {
		this.program = program;
		this.passwordFile = passwordFile;
	}

	/**
	 * Get an instance of this class
	 * @return
	 */
	public static HTPasswdUserUtils getInstance() {
		return new HTPasswdUserUtils();
	}

	/**
	 * Adds the specified user to the password file.  If the user already exists in the file,
	 * this password will replace the old password.
	 * The password is sent to htpasswd on standard input, so it is not visible in the process list.
	 * @param user
	 * @param password
	 * @throws IOException if htpasswd cannot be started, exits with a non-zero code, or does not finish
	 */
	public void addUser( String user, String password ) throws IOException {
		if (user == null || user.isEmpty())
			throw new IOException( "Username is empty." );
		// htpasswd writes a newline in a username into the file, which then holds an extra line.
		if (user.chars().anyMatch( Character::isISOControl ))
			throw new IOException( "Username \"" + user.replaceAll( "\\p{Cntrl}", "?" )
					+ "\" contains a control character, which the password file does not allow." );
		if (user.contains( ":" ))
			throw new IOException( "Username \"" + user + "\" contains a colon, which the password file does not allow." );
		if (password == null || password.isEmpty())
			throw new IOException( "Password for user " + user + " is empty." );
		// htpasswd -i reads only the first line of the password.
		if (password.chars().anyMatch( c -> c == '\n' || c == '\r' || c == '\0' ))
			throw new IOException( "Password for user " + user
					+ " contains a line break or NUL character, which htpasswd does not read." );

		try {
			runCommand( getAddUserCommand( user ), password, TIMEOUT_SECONDS );
		} catch (IOException e) {
			throw new IOException( "Could not save the password for user " + user + " to " + passwordFile + ". "
					+ e.getMessage(), e );
		}
	}

	List<String> getAddUserCommand( String user ) {
		return Arrays.asList( program, "-i", passwordFile, user );
	}

	/**
	 * Runs the command, writes stdin to its standard input, and waits for it to exit.
	 * @return the combined standard output and standard error of the command
	 * @throws IOException if the command cannot be started, exits with a non-zero code, or runs longer than
	 *                     timeoutSeconds
	 */
	static String runCommand( List<String> command, String stdin, long timeoutSeconds ) throws IOException {
		ProcessBuilder builder = new ProcessBuilder( command );
		builder.redirectErrorStream( true );
		Process process = builder.start();

		// Read the output on another thread so a full pipe buffer cannot block the process. A process that times out
		// keeps its reader busy until it exits, so each command gets its own thread rather than one from a shared pool.
		CompletableFuture<String> output = new CompletableFuture<>();
		Thread reader = new Thread( () -> output.complete( readAll( process.getInputStream() ) ),
				"htpasswd output reader" );
		reader.setDaemon( true );
		reader.start();

		try (OutputStream in = process.getOutputStream()) {
			if (stdin != null)
				in.write( stdin.getBytes( StandardCharsets.UTF_8 ) );
		} catch (IOException e) {
			// The process may exit before reading its input. The exit code reports that failure.
		}

		// A process that is still running is left to finish. htpasswd empties the password file before copying the
		// new entries into it, so killing it can leave the file empty or cut short.
		boolean finished;
		try {
			finished = process.waitFor( timeoutSeconds, TimeUnit.SECONDS );
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException( "Interrupted while waiting for " + command.get( 0 ) + ".", e );
		}
		if (!finished)
			throw new IOException( command.get( 0 ) + " did not finish within " + timeoutSeconds + " seconds." );

		String text = output.join().trim();
		int exitCode = process.exitValue();
		if (exitCode != 0)
			throw new IOException( command.get( 0 ) + " exited with code " + exitCode + ". Output: " + text );

		return text;
	}

	private static String readAll( InputStream stream ) {
		try (InputStream in = stream) {
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			byte[] buffer = new byte[4096];
			int read;
			while ((read = in.read( buffer )) != -1)
				bytes.write( buffer, 0, read );
			return new String( bytes.toByteArray(), StandardCharsets.UTF_8 );
		} catch (IOException e) {
			return "(could not read the output: " + e.getMessage() + ")";
		}
	}
}
