<%-- Displays the warnings an action saved in the session before a redirect, then removes the warnings. --%>
<logic:present name="schedulerWarning" scope="session">

<div id="wide-content" style="margin-bottom: 20px;">

	<div class="box-style1">

		<div class="title">

			<h2><span style="color:red">Email Not Sent</span></h2>

		</div>

		<div class="content" style="text-align:center;">
			<div style="color:red; width:60%; text-align:left;margin: 0 auto;">
				<bean:write name="schedulerWarning" scope="session"/>
			</div>
		</div>

	</div>

</div>
<% session.removeAttribute("schedulerWarning"); %>
</logic:present>

<% if (session.getAttribute("htaccessWarning") != null || session.getAttribute("htaccessLinkWarning") != null) { %>

<div id="wide-content" style="margin-bottom: 20px;">

	<div class="box-style1">

		<div class="title">

			<h2><span style="color:red">Data Folder Access Not Updated</span></h2>

		</div>

		<div class="content" style="text-align:center;">
			<div style="color:red; width:60%; text-align:left;margin: 0 auto;">
				<logic:present name="htaccessWarning" scope="session">
					<p><bean:write name="htaccessWarning" scope="session"/></p>
				</logic:present>
				<logic:present name="htaccessLinkWarning" scope="session">
					<p><bean:write name="htaccessLinkWarning" scope="session"/></p>
				</logic:present>
			</div>
		</div>

	</div>

</div>
<% session.removeAttribute("htaccessWarning"); session.removeAttribute("htaccessLinkWarning"); %>
<% } %>

<logic:present name="htpasswdWarning" scope="session">

<div id="wide-content" style="margin-bottom: 20px;">

	<div class="box-style1">

		<div class="content" style="text-align:center;">
			<div style="color:red; width:60%; text-align:left;margin: 0 auto;">
				<bean:write name="htpasswdWarning" scope="session"/>
			</div>
		</div>

	</div>

</div>
<% session.removeAttribute("htpasswdWarning"); %>
</logic:present>
