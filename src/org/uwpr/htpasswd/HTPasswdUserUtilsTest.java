package org.uwpr.htpasswd;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import junit.framework.TestCase;

/**
 * Runs HTPasswdUserUtils against the java executable of the running JDK in place of htpasswd, so the tests
 * run on any machine.
 */
public class HTPasswdUserUtilsTest extends TestCase {

	private static final String JAVA = System.getProperty( "java.home" ) + File.separator + "bin" + File.separator + "java";
	private static final String PASSWORD_FILE = "/net/pr/vol1/ProteomicsResource/pr_passwords";

	/**
	 * The password used to be appended to the command with -b, where a space split it into two arguments and the
	 * process list displayed it.
	 */
	public void testAddUserCommandDoesNotContainThePassword() {
		HTPasswdUserUtils utils = new HTPasswdUserUtils( JAVA, PASSWORD_FILE );
		assertEquals( "The command must read the password from standard input and name the user as one argument",
				Arrays.asList( JAVA, "-i", PASSWORD_FILE, "jane doe" ), utils.getAddUserCommand( "jane doe" ) );
	}

	/**
	 * A password with a space must reach the program's standard input unchanged.
	 */
	public void testRunCommandWritesStdinUnchanged() throws IOException {
		Path dir = Files.createTempDirectory( "htpasswdtest" );
		Path source = dir.resolve( "StdinEcho.java" );
		try {
			String program = "public class StdinEcho { public static void main(String[] args) throws Exception {"
					+ " System.out.print(new String(System.in.readAllBytes(), \"UTF-8\") + \"|\" + args.length); } }";
			Files.write( source, program.getBytes( StandardCharsets.UTF_8 ) );
			List<String> command = Arrays.asList( JAVA, source.toString(), "-i", PASSWORD_FILE, "jdoe" );
			String output = HTPasswdUserUtils.runCommand( command, "pass word", 60 );
			assertEquals( "The program must receive the whole password on standard input and three arguments",
					"pass word|3", output );
		} finally {
			Files.deleteIfExists( source );
			Files.deleteIfExists( dir );
		}
	}

	/**
	 * addUser used to return without waiting for htpasswd, so a write that failed was reported as a success.
	 */
	public void testAddUserThrowsWhenTheProgramExitsWithAnError() {
		// java rejects -i as an unrecognized option and exits with a non-zero code.
		HTPasswdUserUtils utils = new HTPasswdUserUtils( JAVA, PASSWORD_FILE );
		try {
			utils.addUser( "jdoe", "secret" );
			fail( "addUser must throw when the program exits with a non-zero code" );
		} catch (IOException e) {
			assertTrue( "The message must name the user: " + e.getMessage(), e.getMessage().contains( "jdoe" ) );
			assertTrue( "The message must give the exit code: " + e.getMessage(), e.getMessage().contains( "exited with code" ) );
			assertTrue( "The message must include the program output: " + e.getMessage(), e.getMessage().contains( "-i" ) );
		}
	}

	public void testAddUserThrowsWhenTheProgramCannotStart() {
		HTPasswdUserUtils utils = new HTPasswdUserUtils( JAVA + "-does-not-exist", PASSWORD_FILE );
		try {
			utils.addUser( "jdoe", "secret" );
			fail( "addUser must throw when the program cannot be started" );
		} catch (IOException e) {
			assertTrue( "The message must name the user: " + e.getMessage(), e.getMessage().contains( "jdoe" ) );
		}
	}

	public void testAddUserRejectsAUsernameWithAColon() {
		HTPasswdUserUtils utils = new HTPasswdUserUtils( JAVA, PASSWORD_FILE );
		try {
			utils.addUser( "j:doe", "secret" );
			fail( "addUser must reject a username the password file cannot hold" );
		} catch (IOException e) {
			assertTrue( "The message must explain the colon: " + e.getMessage(), e.getMessage().contains( "colon" ) );
		}
	}

	public void testRunCommandReturnsTheOutputOnSuccess() throws IOException {
		String output = HTPasswdUserUtils.runCommand( Arrays.asList( JAVA, "-version" ), null, 60 );
		assertTrue( "java -version must print a version: " + output, output.contains( "version" ) );
	}
}
