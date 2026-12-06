package org.uwpr.htpasswd;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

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

	/**
	 * htpasswd writes a username with a newline as two lines, and the second is an entry for another username.
	 */
	public void testAddUserRejectsAUsernameWithAControlCharacter() {
		HTPasswdUserUtils utils = new HTPasswdUserUtils( JAVA, PASSWORD_FILE );
		for (String user : new String[] { "jdoe\nengj", "jdoe\rengj", "jdoe\tengj" }) {
			try {
				utils.addUser( user, "secret" );
				fail( "addUser must reject a username with a control character" );
			} catch (IOException e) {
				assertTrue( "The message must explain the control character: " + e.getMessage(),
						e.getMessage().contains( "control character" ) );
			}
		}
	}

	/**
	 * htpasswd -i reads only the first line, so a password with a line break was saved cut short with exit code 0.
	 */
	public void testAddUserRejectsAPasswordWithALineBreak() {
		HTPasswdUserUtils utils = new HTPasswdUserUtils( JAVA, PASSWORD_FILE );
		for (String password : new String[] { "secret\nother", "secret\rother", "secret\0other" }) {
			try {
				utils.addUser( "jdoe", password );
				fail( "addUser must reject a password with a line break or NUL character" );
			} catch (IOException e) {
				assertTrue( "The message must explain the line break: " + e.getMessage(),
						e.getMessage().contains( "line break" ) );
			}
		}
	}

	/**
	 * Existing usernames contain a space, and their password changes must still reach htpasswd.
	 */
	public void testAddUserAcceptsAUsernameWithASpace() {
		// java rejects -i as an unrecognized option, so reaching the program throws a different error.
		HTPasswdUserUtils utils = new HTPasswdUserUtils( JAVA, PASSWORD_FILE );
		try {
			utils.addUser( "jane doe", "secret" );
			fail( "addUser must throw when the program exits with a non-zero code" );
		} catch (IOException e) {
			assertFalse( "A space must not be rejected as a control character: " + e.getMessage(),
					e.getMessage().contains( "control character" ) );
			assertTrue( "The program must run for a username with a space: " + e.getMessage(),
					e.getMessage().contains( "exited with code" ) );
		}
	}

	public void testRunCommandReturnsTheOutputOnSuccess() throws IOException {
		String output = HTPasswdUserUtils.runCommand( Arrays.asList( JAVA, "-version" ), null, 60 );
		assertTrue( "java -version must print a version: " + output, output.contains( "version" ) );
	}

	/**
	 * The output used to be read on a thread of the shared ForkJoinPool. Each htpasswd that timed out kept a thread
	 * of that pool busy, and once all of them were busy runCommand waited for the output with no limit.
	 */
	public void testRunCommandReturnsWhenTheSharedPoolIsBusy() throws Exception {
		int threads = ForkJoinPool.getCommonPoolParallelism();
		CountDownLatch started = new CountDownLatch( threads );
		CountDownLatch release = new CountDownLatch( 1 );
		for (int i = 0; i < threads; i++) {
			ForkJoinPool.commonPool().execute( () -> {
				started.countDown();
				try {
					release.await();
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			} );
		}
		ExecutorService caller = Executors.newSingleThreadExecutor();
		try {
			assertTrue( "Every thread of the shared pool must be busy", started.await( 30, TimeUnit.SECONDS ) );
			Future<String> output = caller.submit(
					() -> HTPasswdUserUtils.runCommand( Arrays.asList( JAVA, "-version" ), null, 60 ) );
			try {
				assertTrue( "runCommand must return the output", output.get( 30, TimeUnit.SECONDS ).contains( "version" ) );
			} catch (TimeoutException e) {
				fail( "runCommand must not wait for a thread of the shared pool" );
			}
		} finally {
			release.countDown();
			caller.shutdownNow();
		}
	}

	/**
	 * htpasswd empties the password file before copying the new entries into it, so killing it can leave the
	 * file empty or cut short.
	 */
	public void testRunCommandDoesNotKillAProgramThatTimesOut() throws IOException, InterruptedException {
		Path dir = Files.createTempDirectory( "htpasswdtest" );
		Path source = dir.resolve( "SlowWriter.java" );
		Path marker = dir.resolve( "finished" );
		try {
			String program = "public class SlowWriter { public static void main(String[] args) throws Exception {"
					+ " Thread.sleep(4000); java.nio.file.Files.createFile(java.nio.file.Paths.get(args[0])); } }";
			Files.write( source, program.getBytes( StandardCharsets.UTF_8 ) );
			List<String> command = Arrays.asList( JAVA, source.toString(), marker.toString() );
			try {
				HTPasswdUserUtils.runCommand( command, null, 1 );
				fail( "runCommand must throw when the program runs longer than the timeout" );
			} catch (IOException e) {
				assertTrue( "The message must report the timeout: " + e.getMessage(), e.getMessage().contains( "did not finish" ) );
			}
			for (int i = 0; i < 60 && !Files.exists( marker ); i++)
				Thread.sleep( 500 );
			assertTrue( "The program must be left to finish after the timeout", Files.exists( marker ) );
		} finally {
			Files.deleteIfExists( marker );
			Files.deleteIfExists( source );
			Files.deleteIfExists( dir );
		}
	}
}
