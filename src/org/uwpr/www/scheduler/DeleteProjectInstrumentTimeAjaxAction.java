/**
 * DeleteProjectInstrumentTimeAjaxAction.java
 * @author Vagisha Sharma
 * May 28, 2011
 */
package org.uwpr.www.scheduler;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.struts.action.*;
import org.json.simple.JSONObject;
import org.uwpr.instrumentlog.*;
import org.uwpr.scheduler.UsageBlockDeletableDecider;
import org.yeastrc.project.Project;
import org.yeastrc.project.ProjectFactory;
import org.yeastrc.www.user.Groups;
import org.yeastrc.www.user.User;
import org.yeastrc.www.user.UserUtils;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 
 */
public class DeleteProjectInstrumentTimeAjaxAction extends Action {

	private static final Logger log = LogManager.getLogger(DeleteProjectInstrumentTimeAjaxAction.class);
	
	public ActionForward execute(ActionMapping mapping, ActionForm form, 
			HttpServletRequest request, HttpServletResponse response) throws Exception {
		
		// User making this request
		User user = UserUtils.getUser(request);
		response.setContentType("application/json");

		if (user == null) {
			return sendError(response, HttpServletResponse.SC_UNAUTHORIZED,
					getResources(request).getMessage("error.login.notloggedin"));
		}
		
        // we need a projectID
        int projectId = 0;
        try {
        	projectId = Integer.parseInt(request.getParameter("projectId"));
        }
        catch(NumberFormatException e) {
        	projectId = 0;
        }
        if(projectId == 0) {
        	return sendError(response, "Invalid projectID: "+projectId+" in request");
        }
        
        // Make sure the user has access to the project
        Project project = null;
        try {
        	project = ProjectFactory.getProject(projectId);
        	if(!project.checkAccess(user.getResearcher())) {
        		return sendError(response, "User does not have access to delete instrument time for project");
        	}

        	// An archived project's instrument time cannot be changed.
        	if(project.isArchived()) {
        		return sendError(response, "This project is archived. Unarchive it before changing instrument time.");
        	}
        }
        catch(Exception e) {
        	log.error("Error checking access to project ID: "+projectId, e);
        	return sendError(response, "Error loading project to check access. "+e.getMessage());
        }
        
        // get the usage block ID(s)
        List<Integer> usageBlockIds = new ArrayList<Integer>();
        String usageBlockIdString = request.getParameter("usageBlockIds");
        if(usageBlockIdString == null) {
        	return sendError(response, "No usage block IDs found in the request");
        }
        String[] tokens = usageBlockIdString.split(",");
        for(String token: tokens) {

        	try {
        		usageBlockIds.add(Integer.parseInt(token));
        	}
        	catch(NumberFormatException e) {
        		return sendError(response, "Invalid usageBlockId: "+token+" in request");
        	}
        }
        
        if(usageBlockIds.size() == 0) {
        	return sendError(response, "Invalid usageBlockId: "+request.getParameter("usageBlockId")+" in request");
        }
        
        List<Integer> blockIdsToDelete = new ArrayList<Integer>();

		Integer instrumentId = null;
		List<UsageBlockBase> usageBlocks = new ArrayList<UsageBlockBase>();
        for(int usageBlockId: usageBlockIds) {
        	
        	UsageBlockBase usageBlock = UsageBlockBaseDAO.getUsageBlockBase(usageBlockId);
        	if(usageBlock == null) {
        		return sendError(response, "No usage block found for usageBlockId: "+usageBlockId);
        	}

        	// usageBlockIds and projectId are separate request parameters, so verify that all usage blocks
        	// belong to the projectId in the request.
        	if(usageBlock.getProjectID() != projectId) {
        		return sendError(response, "Usage block "+usageBlockId+" is not scheduled for project "+projectId+".");
        	}

			usageBlocks.add(usageBlock);

        	StringBuilder errorMessage = new StringBuilder();
        	if(!UsageBlockDeletableDecider.getInstance().isBlockDeletable(usageBlock, user, errorMessage)) {
        		return sendError(response, errorMessage.toString());
        	}

			log.info("Deleting usage block - Researcher " + user.getIdAndName() + "; " + usageBlock.toString());
			blockIdsToDelete.add(usageBlockId);
			instrumentId = usageBlock.getInstrumentID();
        }

		// This action is called via the calendar.  The requested blocks will be deleted.
		// 10.28.2022 - We don't have to keep the deleted blocks in the database since we are no longer billing
		// sign-up cost for deleted blocks.
		for (UsageBlockBase usageBlock: usageBlocks)
		{
			log.info("Deleting usage block: Researcher: " + user.getIdAndName() + "; " + usageBlock.toString());
			InstrumentUsageDAO.getInstance().purge(usageBlock, user.getResearcher());
		}


		// Email admins
		boolean emailProjectResearchers = !Groups.getInstance().isAdministrator(user.getResearcher());
		MsInstrument instrument = MsInstrumentUtils.instance().getMsInstrument(instrumentId);
		boolean emailSent = ProjectInstrumentUsageUpdateEmailer.getInstance().sendEmail(project, instrument, user.getResearcher(),
				usageBlocks, null,
				ProjectInstrumentUsageUpdateEmailer.Action.DELETED, null, emailProjectResearchers);

		JSONObject json = new JSONObject();
		json.put("response_type", "SUCCESS");
		if (!emailSent)
		{
			json.put("warning", ProjectInstrumentUsageUpdateEmailer.emailFailedWarning(ProjectInstrumentUsageUpdateEmailer.Action.DELETED));
		}
		response.getWriter().write(json.toJSONString());
        return null;
	}

	private ActionForward sendError(HttpServletResponse response, String errorMessage) throws IOException {
		return sendError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, errorMessage);
	}

	private ActionForward sendError(HttpServletResponse response, int status, String errorMessage) throws IOException {
		JSONObject json = new JSONObject();
		json.put("message", errorMessage);
		json.put("response_type", "ERROR");
		response.getWriter().write(json.toJSONString());
		response.setStatus(status);
		return null;
	}
}
