package org.uwpr.www.scheduler;

import junit.framework.TestCase;
import org.uwpr.instrumentlog.MsInstrument;
import org.uwpr.instrumentlog.UsageBlockBase;
import org.uwpr.www.scheduler.ProjectInstrumentUsageUpdateEmailer.Action;
import org.yeastrc.project.BilledProject;
import org.yeastrc.project.Researcher;

import javax.mail.Address;
import javax.mail.MessagingException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Guards the report of a notification email that was not sent. sendEmail logged the failure and
 * returned nothing, so the scheduler reported success with no sign that nobody had been notified.
 */
public class ProjectInstrumentUsageUpdateEmailerTest extends TestCase
{
    public final void testFailedSendReturnsFalse()
    {
        boolean sent = send(new ProjectInstrumentUsageUpdateEmailer.MailSender() {
            public void send(String subject, String text, Address[] toAddresses, Address[] bccAddresses)
                    throws MessagingException
            {
                throw new MessagingException("Could not connect to SMTP host");
            }
        });

        assertFalse("sendEmail should return false when the send throws", sent);
    }

    public final void testUncheckedFailureReturnsFalse()
    {
        boolean sent = send(new ProjectInstrumentUsageUpdateEmailer.MailSender() {
            public void send(String subject, String text, Address[] toAddresses, Address[] bccAddresses)
            {
                throw new IllegalStateException("Mail properties were not initialized");
            }
        });

        assertFalse("sendEmail should return false when the mail configuration is missing", sent);
    }

    public final void testSuccessfulSendReturnsTrue()
    {
        final String[] sentSubject = new String[1];
        boolean sent = send(new ProjectInstrumentUsageUpdateEmailer.MailSender() {
            public void send(String subject, String text, Address[] toAddresses, Address[] bccAddresses)
            {
                sentSubject[0] = subject;
            }
        });

        assertTrue("sendEmail should return true when the send does not throw", sent);
        assertEquals("The email subject should name the action and the instrument",
                "UWPR - Instrument usage ADDED on Lumos", sentSubject[0]);
    }

    public final void testNoRecipientsSendsNothingAndReturnsTrue()
    {
        final boolean[] sendCalled = new boolean[1];
        boolean sent = send(Collections.<Researcher>emptyList(), new ProjectInstrumentUsageUpdateEmailer.MailSender() {
            public void send(String subject, String text, Address[] toAddresses, Address[] bccAddresses)
            {
                sendCalled[0] = true;
            }
        });

        assertTrue("sendEmail should return true when there are no recipients", sent);
        assertFalse("sendEmail should not send when there are no recipients", sendCalled[0]);
    }

    public final void testAdminWithNoEmailIsSkipped()
    {
        Researcher admin = new Researcher();
        admin.setEmail("admin@example.org");
        Researcher noEmail = new Researcher();
        Researcher blankEmail = new Researcher();
        blankEmail.setEmail(" ");

        final Address[][] sentBcc = new Address[1][];
        boolean sent = send(new BilledProject(), false, Arrays.asList(noEmail, admin, blankEmail),
                new ProjectInstrumentUsageUpdateEmailer.MailSender() {
            public void send(String subject, String text, Address[] toAddresses, Address[] bccAddresses)
            {
                sentBcc[0] = bccAddresses;
            }
        });

        assertTrue("sendEmail should send to the admins that have an email", sent);
        assertEquals("An admin with no email should not be a recipient", 1, sentBcc[0].length);
        assertEquals("admin@example.org", sentBcc[0][0].toString());
    }

    public final void testProjectResearcherWithNoEmailIsSkipped()
    {
        Researcher member = new Researcher();
        member.setEmail("member@example.org");

        BilledProject project = new BilledProject();
        project.setPI(new Researcher());
        project.setResearchers(Arrays.asList(new Researcher(), member));

        final Address[][] sentTo = new Address[1][];
        boolean sent = send(project, true, Collections.<Researcher>emptyList(),
                new ProjectInstrumentUsageUpdateEmailer.MailSender() {
            public void send(String subject, String text, Address[] toAddresses, Address[] bccAddresses)
            {
                sentTo[0] = toAddresses;
            }
        });

        assertTrue("sendEmail should send to the project researchers that have an email", sent);
        assertEquals("A PI or project researcher with no email should not be a recipient", 1, sentTo[0].length);
        assertEquals("member@example.org", sentTo[0][0].toString());
    }

    public final void testWarningNamesTheAction()
    {
        assertEquals("The warning for new time should say the time was scheduled",
                "Your instrument time was scheduled, but the notification email could not be sent.",
                ProjectInstrumentUsageUpdateEmailer.emailFailedWarning(Action.ADDED));
        assertEquals("The warning for edited time should say the time was updated",
                "Your instrument time was updated, but the notification email could not be sent.",
                ProjectInstrumentUsageUpdateEmailer.emailFailedWarning(Action.EDITED));
        assertEquals("The warning for deleted time should say the time was deleted",
                "Your instrument time was deleted, but the notification email could not be sent.",
                ProjectInstrumentUsageUpdateEmailer.emailFailedWarning(Action.DELETED));
    }

    private static boolean send(ProjectInstrumentUsageUpdateEmailer.MailSender mailSender)
    {
        Researcher admin = new Researcher();
        admin.setEmail("admin@example.org");
        return send(Collections.singletonList(admin), mailSender);
    }

    private static boolean send(List<Researcher> admins, ProjectInstrumentUsageUpdateEmailer.MailSender mailSender)
    {
        return send(new BilledProject(), false, admins, mailSender);
    }

    private static boolean send(BilledProject project, boolean includeProjectResearchers, List<Researcher> admins,
                                ProjectInstrumentUsageUpdateEmailer.MailSender mailSender)
    {
        project.setTitle("Test project");

        MsInstrument instrument = new MsInstrument(1, "Lumos", "", true, true);

        Researcher user = new Researcher();
        user.setFirstName("Test");
        user.setLastName("User");

        return ProjectInstrumentUsageUpdateEmailer.getInstance().sendEmail(project, instrument, user,
                Collections.<UsageBlockBase>emptyList(), null, Action.ADDED, null,
                includeProjectResearchers, admins, mailSender);
    }
}
