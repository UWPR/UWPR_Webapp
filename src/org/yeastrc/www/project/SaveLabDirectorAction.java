/**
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
import org.yeastrc.www.user.Groups;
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
 * SaveLabDirectorAction.java
 * @author Vagisha Sharma
 * Jul 19, 2010
 * 
 */
public class SaveLabDirectorAction extends Action {

	private static final Logger log = LogManager.getLogger(SaveLabDirectorAction.class.getName());
	
	public ActionForward execute( ActionMapping mapping,
			ActionForm form,
			HttpServletRequest request,
			HttpServletResponse response )
	throws Exception {

		// User making this request
		User user = UserUtils.getUser(request);
		if (user == null) {
			ActionErrors errors = new ActionErrors();
			errors.add("username", new ActionMessage("error.login.notloggedin"));
			saveErrors( request, errors );
			return mapping.findForward("authenticate");
		}

		
		// Are we adding an existing user to the Lab Directors group?
		int researcherId = ((AddLabDirectorForm)form).getResearcherId();
		
		// There was no researcherID in the form, we are creating a new user first.
		boolean newResearcher = researcherId <= 0;
		if(newResearcher) {
			
			// The Researcher we're creating.
			Researcher researcher = new Researcher();

			
			// Set our variables from the form
			String firstName = ((AddLabDirectorForm)form).getFirstName();
			String lastName = ((AddLabDirectorForm)form).getLastName();
			String email = ((AddLabDirectorForm)form).getEmail();
			String degree = ((AddLabDirectorForm)form).getDegree();
			String department = ((AddLabDirectorForm)form).getDepartment();
			String organization = ((AddLabDirectorForm)form).getOrganization();
			String state = ((AddLabDirectorForm)form).getState();
			String zip = ((AddLabDirectorForm)form).getZipCode();
			String country = ((AddLabDirectorForm)form).getCountry();
			boolean sendEmail = ((AddLabDirectorForm)form).getSendEmail();
			
			// Set any empty variables to null
			// Only possible empty value is zip code
			if (zip.equals("")) { zip = null; }
			
			
			// Make sure this email doesn't already exist!
			if (UserUtils.emailExists(email) != -1) {
				ActionErrors errors = new ActionErrors();
				errors.add("username", new ActionMessage("error.register.emailtaken"));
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

			log.info("Saving new researcher to database. Will be added to Lab Directors group: "+researcher.getListing());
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
					Groups.getInstance().addToGroup( "Lab Directors", researcher.getID(), conn );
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
						text += ((Researcher) (user.getResearcher())).getFirstName() + " ";
						text += ((Researcher) (user.getResearcher())).getLastName() + ".\n\n";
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
						errors.add("email", new ActionMessage("error.labdirector.emailfailed", reference));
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
						errors.add("email", new ActionMessage("error.labdirector.savefailed", reference));
					else
						errors.add("email", new ActionMessage("error.researcher.saveerror"));
					saveErrors( request, errors );
					return mapping.findForward("Failure");
				}
			}
			finally {
				DBConnectionManager.endTransactionAndClose( conn, committed );
			}

			researcherId = researcher.getID();
			try { Groups.getInstance().reloadGroups(); }
			catch (SQLException e) { log.error("Error reloading the groups after adding Lab Director " + researcherId, e); }

			// A new account is on no project, so a failed write only matters once it is given data folders.
			if (newUser != null) {
				try { HTPasswdUserUtils.getInstance().addUser( newUser.getUsername(), newPassword ); }
				catch (IOException e) {
					String reference = UUID.randomUUID().toString();
					log.error("Error saving the data server password [" + reference + "] for user " + newUser.getUsername(), e);
					request.getSession().setAttribute( HTPasswdUserUtils.WARNING_ATTRIBUTE,
							getResources( request ).getMessage( "warning.htpasswd.labdirector", reference ) );
				}
			}
		}
		else {
			log.info("Adding lab director. ID: "+researcherId+". Requesting user: "+user.getID()+"; "+user.getResearcher().getLastName());
		
			// Add this researcher to the "Lab Directors" group. A new researcher was added inside the transaction above.
			Groups groupMan = Groups.getInstance();
			try {
				// First check if this researcher is already a Lab Director
				boolean member = groupMan.isMember(researcherId, "Lab Directors");
				if(member) {
					ActionErrors errors = new ActionErrors();
					errors.add("project", new ActionMessage("error.labdir.exists"));
					saveErrors( request, errors );
					return mapping.findForward("Failure");
				}
				else {
					groupMan.addToGroup("Lab Directors", researcherId);
				}
			} catch (Exception e) {
				ActionErrors errors = new ActionErrors();
				errors.add("access", new ActionMessage("error.groups.adddberror"));
				saveErrors( request, errors );
				return mapping.findForward("Failure");
			}
		}

		Researcher newLabDir = new Researcher();
		newLabDir.load(researcherId);
		request.setAttribute("labDirName", newLabDir.getListing());
		// Forward them on to the happy success page!
		return mapping.findForward("Success");
	}
}
