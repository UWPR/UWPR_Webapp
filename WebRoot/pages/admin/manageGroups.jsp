<%@ taglib uri="/WEB-INF/yrc-www.tld" prefix="yrcwww" %>
<%@ taglib uri="/WEB-INF/struts-html.tld" prefix="html" %>
<%@ taglib uri="/WEB-INF/struts-bean.tld" prefix="bean" %>
<%@ taglib uri="/WEB-INF/struts-logic.tld" prefix="logic" %>

<yrcwww:notauthenticated>
 <logic:forward name="authenticate" />
</yrcwww:notauthenticated>

<logic:empty name="groupList">
  <logic:forward name="manageGroups" />
</logic:empty>
 
<%@ include file="/includes/header.jsp" %>

<%@ include file="/includes/errors.jsp" %>

<yrcwww:contentbox title="Manage Groups">

 <P>Click on the name of the group whose members you'd like to manage:

  <UL>
   <logic:iterate id="name" name="groupList">
     <LI><html:link href="/pr/manageGroupMembers.do" paramId="groupName" paramName="name"><bean:write name="name"/></html:link>
   </logic:iterate>
  </UL>

</yrcwww:contentbox>

<yrcwww:contentbox title="Data Folder Access">

 <P>The members of the HTAccess Staff group are listed in the .htaccess file of every project data folder.
 After a change to its members, or to a member's username, refresh the .htaccess files.

 <logic:present name="htaccessWrittenFiles" scope="session">
  <P>Wrote <bean:write name="htaccessWrittenFiles" scope="session"/> .htaccess files.
 </logic:present>
 <% session.removeAttribute("htaccessWrittenFiles"); %>

 <form action="/pr/refreshAllHTAccessFiles.do" method="POST"
       onsubmit="this.refresh.disabled = true; this.refresh.value = 'Refreshing...';
                 document.getElementById('refreshing').style.display = 'block';">
  <input type="submit" name="refresh" value="Refresh All .htaccess Files">
 </form>
 <P id="refreshing" style="display:none">Refreshing the .htaccess files. This can take a few minutes.

</yrcwww:contentbox>

<%@ include file="/includes/footer.jsp" %>