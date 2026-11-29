package org.uwpr.www.scheduler;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.uwpr.AdminUtils;
import org.uwpr.AppProperties;
import org.uwpr.instrumentlog.MsInstrument;
import org.uwpr.instrumentlog.UsageBlockBase;
import org.uwpr.scheduler.UsageBlockBaseWithRate;
import org.uwpr.scheduler.UsageBlockPaymentInformation;
import org.uwpr.www.EmailUtils;
import org.uwpr.www.util.TimeUtils;
import org.yeastrc.project.Project;
import org.yeastrc.project.Researcher;
import org.yeastrc.project.payment.PaymentMethod;

import javax.mail.*;
import javax.mail.internet.AddressException;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.util.*;

/**
 * Created by vsharma on 6/14/2016.
 */
public class ProjectInstrumentUsageUpdateEmailer
{
    private static ProjectInstrumentUsageUpdateEmailer instance = new ProjectInstrumentUsageUpdateEmailer();

    private static final Logger log = LogManager.getLogger(ProjectInstrumentUsageUpdateEmailer.class);

    public enum Action
    {
        ADDED,
        EDITED,
        DELETED,
        PURGED
    }

    /**
     * Session attribute holding the emailFailedWarning text for an action that ends in a redirect.
     * /includes/warnings.jsp, included from /includes/errors.jsp, displays the text and removes the attribute.
     */
    public static final String WARNING_ATTRIBUTE = "schedulerWarning";

    interface MailSender
    {
        void send(String subject, String text, Address[] toAddresses, Address[] bccAddresses) throws MessagingException;
    }

    private ProjectInstrumentUsageUpdateEmailer() {}

    public static ProjectInstrumentUsageUpdateEmailer getInstance() {
        return instance;
    }

    /**
     * Returns the email addresses of the given researchers. A researcher with no email is left out,
     * so that the other recipients still get the email.
     */
    private static Address[] getAddresses(List<Researcher> researchers) throws AddressException
    {
        List<Address> addresses = new ArrayList<Address>();
        for (Researcher researcher : researchers)
        {
            if (researcher == null)
            {
                continue;
            }
            String email = researcher.getEmail();
            if (email == null || email.trim().length() == 0)
            {
                log.warn("Researcher " + researcher.getID() + " has no email and was left out of the project instrument update email.");
                continue;
            }
            addresses.addAll(Arrays.asList(InternetAddress.parse(email)));
        }
        return addresses.toArray(new Address[0]);
    }

    /**
     * Returns the message displayed to the user when the instrument time was saved and the
     * notification email was not sent.
     */
    public static String emailFailedWarning(Action action)
    {
        String done;
        switch (action)
        {
            case ADDED:
                done = "scheduled";
                break;
            case EDITED:
                done = "updated";
                break;
            default:
                done = "deleted";
        }
        return "Your instrument time was " + done + ", but the notification email could not be sent.";
    }

    /**
     * Sends the notification email. Returns false if the send failed. The failure is logged and
     * never thrown, because the caller has already saved the change to the instrument time.
     * Returns true without sending when there are no recipients.
     */
    public boolean sendEmail(Project project, MsInstrument instrument, Researcher user,
                          List<? extends UsageBlockBase> blocks,
                          UsageBlockPaymentInformation paymentInfo,
                          Action action, String actionDetailMessage,
                          boolean includeProjectResearchers) {

        return sendEmail(project, instrument, user, blocks, paymentInfo, action, actionDetailMessage,
                includeProjectResearchers, AdminUtils.getNotifyAdmins(), EmailUtils::sendMail);
    }

    boolean sendEmail(Project project, MsInstrument instrument, Researcher user,
                      List<? extends UsageBlockBase> blocks,
                      UsageBlockPaymentInformation paymentInfo,
                      Action action, String actionDetailMessage,
                      boolean includeProjectResearchers,
                      List<Researcher> admins, MailSender mailSender) {

        log.info("Sending project instrument update email");

         try
         {
            Address[] bccAddress = getAddresses(admins);
            Address[] toAddresses = null;
            if(includeProjectResearchers)
            {
                List<Researcher> recipients = new ArrayList<Researcher>();
                recipients.add(project.getPI());
                recipients.addAll(project.getResearchers());
                toAddresses = getAddresses(recipients);
            }

            if (bccAddress.length == 0 && (toAddresses == null || toAddresses.length == 0))
            {
                log.warn("No recipients for the project instrument update email. No email was sent.");
                return true;
            }

            // set the subject
            StringBuilder subject = new StringBuilder("UWPR - Instrument usage ");
            subject.append(action);
            subject.append(" on ").append(instrument.getName());

            // set the message body
            StringBuilder usageDetails = new StringBuilder();
            usageDetails.append("UWPR Instrument usage ").append(action.name()).append("\n");
            if(actionDetailMessage != null)
            {
                usageDetails.append(actionDetailMessage).append("\n");
            }
            usageDetails.append("Instrument: ").append(instrument.getName()).append("\n");
            usageDetails.append("Project ID: " + project.getID() + "\n");
            usageDetails.append("Project title: " + project.getTitle() + "\n");
            usageDetails.append("User: " + user.getFullName() + "\n");
            usageDetails.append("User ID: " + user.getID() + "\n");

            usageDetails.append("Project URL: " + AppProperties.getHost() + "/pr/viewProject.do?ID="+project.getID()+"\n");

            if(paymentInfo != null)
            {
                for (int i = 0; i < paymentInfo.getCount(); i++)
                {

                    PaymentMethod pm = paymentInfo.getPaymentMethod(i);
                    BigDecimal perc = paymentInfo.getPercent(i);
                    usageDetails.append("Payment method").append(perc.doubleValue() < 100.0 ? " " + perc.toString() + "%: " : ": ")
                            .append(pm.getDisplayString()).append("\n");
                }
            }

            BigDecimal setupCost = BigDecimal.ZERO;
            BigDecimal instrumentCost = BigDecimal.ZERO;
            boolean hasRate = false;

            StringBuilder usageBlockDetails = new StringBuilder();
            if(action.equals(Action.EDITED))
            {
                usageBlockDetails.append("New usage details: \n");
            }
            else if (action.equals(Action.DELETED))
            {
                usageBlockDetails.append("Deleted block details: \n");
            }
            else
            {
                usageBlockDetails.append("Usage details: \n");
            }
            Map<Integer, String> userIdMap = new HashMap<Integer, String>();

            for(UsageBlockBase block: blocks)
            {
                String operator = userIdMap.get(block.getInstrumentOperatorId());
                if(operator == null)
                {
                    Researcher instrumentOperator = new Researcher();
                    instrumentOperator.load(block.getInstrumentOperatorId());
                    operator = instrumentOperator.getFullName();
                    userIdMap.put(block.getInstrumentOperatorId(), operator);
                }
                usageBlockDetails.append("Block ID: ").append(block.getID()).append(" ")
                        .append(TimeUtils.format(block.getStartDate())).append(" - ")
                        .append(TimeUtils.format(block.getEndDate()));

                if(operator != null)
                {
                    usageBlockDetails.append(", operator: ").append(operator);
                }

                if(block instanceof UsageBlockBaseWithRate)
                {
                    hasRate = true;
                    UsageBlockBaseWithRate blkWRate = (UsageBlockBaseWithRate) block;
                    BigDecimal blkSetupCost = blkWRate.getSetupCost();
                    BigDecimal blkInstrCost = blkWRate.getInstrumentCost();

                    setupCost = setupCost.add(blkSetupCost);
                    instrumentCost = instrumentCost.add(blkInstrCost);

                    usageBlockDetails.append(", ")
                            .append("setup: $" + blkSetupCost)
                            .append(" instrument: $").append(blkInstrCost);
                }

                usageBlockDetails.append("\n");
            }

            if(hasRate) {
                usageDetails.append("Setup cost: $").append(setupCost);
                usageDetails.append("\n");
                usageDetails.append("Instrument cost: $").append(instrumentCost);
                usageDetails.append("\n");
                usageDetails.append("Total cost: $").append(setupCost.add(instrumentCost));
                usageDetails.append("\n");
            }
            usageDetails.append("\n");

            usageDetails.append(usageBlockDetails);
            usageDetails.append("\n\nThank you,\nThe UW Proteomics Resource\n");

            System.out.println(usageDetails);


            // send the message
             mailSender.send(subject.toString(), usageDetails.toString(), toAddresses, bccAddress);
             return true;

        } catch (Exception e) {
            log.error("Error sending email about instrument usage update" , e);
            return false;
        }

    }
}
