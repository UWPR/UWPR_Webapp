package org.yeastrc.www.admin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.struts.action.Action;
import org.apache.struts.action.ActionErrors;
import org.apache.struts.action.ActionForm;
import org.apache.struts.action.ActionForward;
import org.apache.struts.action.ActionMapping;
import org.apache.struts.action.ActionMessage;
import org.uwpr.data.DataURISearcher;
import org.uwpr.htpasswd.HTAccessFileUtils;
import org.yeastrc.project.Project;
import org.yeastrc.project.ProjectFactory;
import org.yeastrc.www.user.Groups;
import org.yeastrc.www.user.User;
import org.yeastrc.www.user.UserUtils;

/**
 * Rewrites the .htaccess files of all project data links. Run it after a change to the members of the HTAccess Staff
 * group or to a member's username.
 */
public class RefreshAllHTAccessFilesAction extends Action {

	private static final Logger log = LogManager.getLogger(RefreshAllHTAccessFilesAction.class);

	/** Session attribute holding the number of .htaccess files written. manageGroups.jsp displays and removes it. */
	public static final String WRITTEN_FILES_ATTRIBUTE = "htaccessWrittenFiles";

	public ActionForward execute( ActionMapping mapping,
								  ActionForm form,
								  HttpServletRequest request,
								  HttpServletResponse response )
	throws Exception {

		User user = UserUtils.getUser(request);
		if (user == null) {
			ActionErrors errors = new ActionErrors();
			errors.add("username", new ActionMessage("error.login.notloggedin"));
			saveErrors( request, errors );
			return mapping.findForward("authenticate");
		}

		if (!Groups.getInstance().isMember(user.getResearcher().getID(), Groups.ADMIN)) {
			ActionErrors errors = new ActionErrors();
			errors.add("access", new ActionMessage("error.access.invalidgroup"));
			saveErrors( request, errors );
			return mapping.findForward("Failure");
		}

		// Refresh only on POST, so following a link cannot start a refresh.
		if (!"POST".equals( request.getMethod() ))
			return mapping.findForward("Success");

		// Reloaded so that a change made to the HTAccess Staff group in the database is used.
		Groups.getInstance().reloadGroups();

		List<Integer> projectIds = DataURISearcher.getInstance().getProjectIDsWithDataLinks();
		List<String> failedDirectories = new ArrayList<>();
		List<String> unusableLinks = new ArrayList<>();
		int writtenFiles = 0;
		for (int projectId : projectIds) {
			try {
				Project project = ProjectFactory.getProject( projectId );
				HTAccessFileUtils.RefreshResult refresh = HTAccessFileUtils.getInstance().refreshAllHTAccessFiles( project );
				failedDirectories.addAll( refresh.failedDirectories );
				unusableLinks.addAll( refresh.unusableLinks );
				writtenFiles += refresh.writtenFiles;
			} catch (Exception e) {
				log.error("Error reading project " + projectId + " or its data links", e);
				failedDirectories.add( "the data folders of project " + projectId );
			}
		}

		if (!failedDirectories.isEmpty()) {
			String reference = UUID.randomUUID().toString();
			String folders = String.join( ", ", failedDirectories );
			log.error("Could not update access [" + reference + "] in " + folders);
			request.getSession().setAttribute( HTAccessFileUtils.WARNING_ATTRIBUTE,
					getResources( request ).getMessage( "warning.htaccess.refreshfailed", folders, reference ) );
		}
		if (!unusableLinks.isEmpty()) {
			request.getSession().setAttribute( HTAccessFileUtils.LINK_WARNING_ATTRIBUTE,
					getResources( request ).getMessage( "warning.htaccess.refreshunusable", String.join( ", ", unusableLinks ) ) );
		}
		// Stored in the session because the response redirects, so reloading the page does not repeat the refresh.
		request.getSession().setAttribute( WRITTEN_FILES_ATTRIBUTE, writtenFiles );

		return mapping.findForward("Success");
	}
}
