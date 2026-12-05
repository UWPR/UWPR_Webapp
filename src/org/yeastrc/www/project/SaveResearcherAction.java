/*
 * Created by Michael Riffle <mriffle@u.washington.edu>
 *
 */

package org.yeastrc.www.project;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.struts.action.*;
import org.uwpr.AppProperties;
import org.uwpr.htpasswd.HTPasswdUserUtils;
import org.uwpr.www.EmailUtils;
import org.yeastrc.db.DBConnectionManager;
import org.yeastrc.project.Researcher;
import org.yeastrc.www.user.User;
import org.yeastrc.www.user.UserUtils;

import javax.mail.Address;
import javax.mail.internet.InternetAddress;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Controller class for editing a project.
 */
public class SaveResearcherAction extends Action {

	private static final Logger log = LogManager.getLogger(SaveResearcherAction.class);

	public ActionForward execute( ActionMapping mapping,
								  ActionForm form,
								  HttpServletRequest request,
								  HttpServletResponse response )
	throws Exception {

		String firstName;
		String lastName;
		String email;
		String degree;
		String department;
		String organization;
		String state;
		String zip;
		String country;
		boolean sendEmail;
		
		// User making this request
		User user = UserUtils.getUser(request);
		if (user == null) {
			ActionErrors errors = new ActionErrors();
			errors.add("username", new ActionMessage("error.login.notloggedin"));
			saveErrors( request, errors );
			return mapping.findForward("authenticate");
		}

		
		// The Researcher we're creating.
		Researcher researcher = new Researcher();

		
		// Set our variables from the form
		firstName = ((EditResearcherForm)form).getFirstName();
		lastName = ((EditResearcherForm)form).getLastName();
		email = ((EditResearcherForm)form).getEmail();
		degree = ((EditResearcherForm)form).getDegree();
		department = ((EditResearcherForm)form).getDepartment();
		organization = ((EditResearcherForm)form).getOrganization();
		state = ((EditResearcherForm)form).getState();
		zip = ((EditResearcherForm)form).getZipCode();
		country = ((EditResearcherForm)form).getCountry();
		sendEmail = ((EditResearcherForm)form).getSendEmail();
		
		// Set any empty variables to null
		// Only possible empty value is zip code
		if (zip.equals("")) { zip = null; }
		
		// If they're changing their email addy, make sure the NEW one isn't already in the database
		if (UserUtils.emailExists(email) != -1) {
			ActionErrors errors = new ActionErrors();
			errors.add("username", new ActionMessage("error.researcher.emailtaken"));
			saveErrors( request, errors );
			return mapping.findForward("Failure");
		}
		
		// The login uses the email address as its username, which must not belong to another account.
		if (sendEmail && UserUtils.userExists(email)) {
			ActionErrors errors = new ActionErrors();
			errors.add("username", new ActionMessage("error.researcher.usernametaken"));
			saveErrors( request, errors );
			return mapping.findForward("Failure");
		}
		
		// Now set the values in the researcher object
		researcher.setFirstName(firstName);
		researcher.setLastName(lastName);
		researcher.setEmail(email);
		researcher.setDegree(degree);
		researcher.setDepartment(department);
		researcher.setOrganization(organization);
		researcher.setState(state);
		researcher.setZipCode(zip);
		researcher.setCountry(country);
		
		// Prepare the login, which is emailed to them
		User newUser = null;
		String newPassword = null;
		if (sendEmail) {
			// Generate a new password
			newPassword = UserUtils.generatePassword();
			newUser = new User();
			newUser.setUsername(email);
			newUser.setPassword(newPassword);
		}

		// The researcher and their login are committed only after the email with the login is sent, so a
		// failed send adds nothing.
		Connection conn = null;
		boolean committed = false;
		try {
			conn = DBConnectionManager.getMainDbConnection();
			conn.setAutoCommit(false);

			// Save the researcher to the database
			try {
				researcher.save( conn );
				if (newUser != null) {
					newUser.setResearcher(researcher);
					newUser.save( conn );
				}
			} catch (Exception e) {
				log.error("Error saving new researcher " + email, e);
				ActionErrors errors = new ActionErrors();
				errors.add("email", new ActionMessage("error.researcher.saveerror"));
				saveErrors( request, errors );
				return mapping.findForward("Failure");
			}

			if (newUser != null) {
				String newUsername = newUser.getUsername();
				try {
					// set the to address
					Address[] toAddress = InternetAddress.parse(email);

					// set the message body
					String text = "Greetings " + firstName + " " + lastName + ",\n\n";

					text += "A new account has been created for you at " + AppProperties.getHost() + " by\n";
					text += ((Researcher)(user.getResearcher())).getFirstName() + " ";
					text += ((Researcher)(user.getResearcher())).getLastName() + ".\n\n";
					text += "You can log into the site using the username and password given below to\n";
					text += "manage data for projects with which you are affiliated.\n\n";
					text += "You can also use this username and password to request new collaborations\n";
					text += "with the UW Proteomics Resource.\n\n";
					text += "Your login information:\n";
					text += "Username: " + newUsername + "\n";
					text += "Password: " + newPassword + "\n\n";
					text += "Thank you,\nThe UW Proteomics Resource\n";

					// send the message
					EmailUtils.sendMail("UWPR Registration Information", text, toAddress);
				}
				catch (Exception e) {
					String reference = UUID.randomUUID().toString();
					log.error("Error sending the new account email [" + reference + "] to " + email, e);
					ActionErrors errors = new ActionErrors();
					errors.add("email", new ActionMessage("error.researcher.emailfailed", reference));
					saveErrors( request, errors );
					return mapping.findForward("Failure");
				}
			}

			try {
				conn.commit();
				committed = true;
			}
			catch (SQLException e) {
				String reference = UUID.randomUUID().toString();
				log.error("Error saving new researcher [" + reference + "] " + email, e);
				ActionErrors errors = new ActionErrors();
				if (newUser != null)
					errors.add("email", new ActionMessage("error.researcher.savefailed", reference));
				else
					errors.add("email", new ActionMessage("error.researcher.saveerror"));
				saveErrors( request, errors );
				return mapping.findForward("Failure");
			}
		}
		finally {
			DBConnectionManager.endTransactionAndClose( conn, committed );
		}

		// A new account is on no project, so a failed write only matters once it is given data folders.
		if (newUser != null) {
			try { HTPasswdUserUtils.getInstance().addUser( newUser.getUsername(), newPassword ); }
			catch (IOException e) {
				String reference = UUID.randomUUID().toString();
				log.error("Error saving the data server password [" + reference + "] for user " + newUser.getUsername(), e);
				request.getSession().setAttribute( HTPasswdUserUtils.WARNING_ATTRIBUTE,
						getResources( request ).getMessage( "warning.htpasswd.researcher", reference ) );
			}
		}
		
		request.setAttribute("saved", "true");

		// Go!
		return mapping.findForward("Success");


	}
	
}