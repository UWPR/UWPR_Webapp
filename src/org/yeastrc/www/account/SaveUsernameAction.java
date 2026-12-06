/*
 * Created by Michael Riffle <mriffle@u.washington.edu>
 *
 */

package org.yeastrc.www.account;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.servlet.http.*;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.struts.action.*;

import org.yeastrc.project.Project;
import org.yeastrc.www.user.*;
import org.uwpr.htpasswd.*;

import com.Ostermiller.util.MD5;

/**
 * Controller class for editing a project.
 */
public class SaveUsernameAction extends Action {

	private static final Logger log = LogManager.getLogger(SaveUsernameAction.class);

	public ActionForward execute( ActionMapping mapping,
								  ActionForm form,
								  HttpServletRequest request,
								  HttpServletResponse response )
	throws Exception {

		String username;

		// User making this request
		User sessionUser = UserUtils.getUser(request);
		if (sessionUser == null) {
			ActionErrors errors = new ActionErrors();
			errors.add("username", new ActionMessage("error.login.notloggedin"));
			saveErrors( request, errors );
			return mapping.findForward("authenticate");
		}

		// The session copy keeps the password from sign-in, which a change in another session makes out of date.
		User user = new User();
		user.load( sessionUser.getResearcher().getID() );

		// Set our variables from the form
		username = ((EditUsernameForm)form).getUsername();
		String password = ((EditUsernameForm)form).getPassword();

		// The htpasswd file needs the plain text password to add an entry under the new username.
		if (!MD5.getHashString(password).equals(user.getPassword())) {
			ActionErrors errors = new ActionErrors();
			errors.add("password", new ActionMessage("error.username.wrongpassword"));
			saveErrors( request, errors );
			return mapping.findForward("Failure");
		}

		// Submitting the current username again retries the password file entry and the .htaccess refresh.
		String pUsername = user.getUsername();
		if (!pUsername.equals(username)) {
			// Make sure their new username doesn't already exist in the database
			if (UserUtils.userExists(username)) {
				ActionErrors errors = new ActionErrors();
				errors.add("username", new ActionMessage("error.register.taken"));
				saveErrors( request, errors );
				return mapping.findForward("Failure");
			}

			// Now set the values in the user object
			user.setUsername(username);

			// The password file is written only after the save succeeds. The unique index on the username refuses
			// a name that another account took after the check above, which must not get this user's password.
			user.save();
			request.getSession().setAttribute( "user", user );
		}

		// When the write fails, the .htaccess files keep the previous username, whose entry holds this user's
		// password. The password file may hold an old entry for the new username that belongs to someone else.
		try { HTPasswdUserUtils.getInstance().addUser( username, password ); }
		catch (IOException e) {
			String reference = UUID.randomUUID().toString();
			log.error("Error saving the data server password [" + reference + "] for user " + username, e);
			request.getSession().setAttribute( HTPasswdUserUtils.WARNING_ATTRIBUTE,
					getResources( request ).getMessage( "warning.htpasswd.username", reference ) );
			request.setAttribute("saved", "true");
			return mapping.findForward("Success");
		}

		// The .htaccess files list usernames, so rewrite them with the new one.
		List<String> failedDirectories = new ArrayList<>();
		List<String> unusableLinks = new ArrayList<>();
		List<Project> projects = new ArrayList<>();
		try {
			projects = user.getProjects();
		} catch (Exception e) {
			log.error("Error reading the projects of user " + username, e);
			failedDirectories.add( "the data folders of your projects" );
		}
		for (Project project : projects) {
			try {
				HTAccessFileUtils.RefreshResult refresh = HTAccessFileUtils.getInstance().refreshAllHTAccessFiles( project );
				failedDirectories.addAll( refresh.failedDirectories );
				unusableLinks.addAll( refresh.unusableLinks );
			} catch (Exception e) {
				log.error("Error reading the data links of project " + project.getID(), e);
				failedDirectories.add( "the data folders of project " + project.getID() );
			}
		}
		if (!failedDirectories.isEmpty()) {
			String reference = UUID.randomUUID().toString();
			String folders = String.join( ", ", failedDirectories );
			log.error("Could not update access [" + reference + "] for user " + username + " in " + folders);
			request.getSession().setAttribute( HTAccessFileUtils.WARNING_ATTRIBUTE,
					getResources( request ).getMessage( "warning.htaccess.folders", folders, reference ) );
		}
		if (!unusableLinks.isEmpty()) {
			request.getSession().setAttribute( HTAccessFileUtils.LINK_WARNING_ATTRIBUTE,
					getResources( request ).getMessage( "warning.htaccess.unusable", String.join( ", ", unusableLinks ) ) );
		}

		request.setAttribute("saved", "true");

		// Go!
		return mapping.findForward("Success");


	}

}
