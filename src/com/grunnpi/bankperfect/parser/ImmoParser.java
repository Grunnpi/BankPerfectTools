package com.grunnpi.bankperfect.parser;

import com.grunnpi.bankperfect.data.BankFile;
import com.grunnpi.bankperfect.data.Statement;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.DecimalFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class ImmoParser extends AbstractParser implements IStatementPreparator
{
    private static final Logger LOG = LoggerFactory.getLogger(ImmoParser.class);

    public static String upperCaseFirst(String value)
    {
        if (!StringUtils.isEmpty(value))
        {
            // Convert String to char array.
            char[] array = value.toCharArray();
            // Modify first element in array.
            array[0] = Character.toUpperCase(array[0]);
            // Return string.
            return new String(array);
        }
        else
            return "";
    }

    private static Double parseAmount(String montant)
    {
        try
        {
            return Double.parseDouble(montant.replace("--", "-").replace(",", ".").replace(" ", ""));
        }
        catch (Exception e)
        {
            return null;
        }
    }

    public List<Statement> prepare(BankFile bankFile, List<String> lines, Map<String, String> mapping,
            final String accountSignature)
    {



        List<Statement> listStatement = new ArrayList<Statement>();
        List<Double> legacyAmounts = new ArrayList<Double>();
        {
            int nbLine = 0;

            String theBien = "";
            String theBail = "";
            String theTypeLot = "";
            String theOperation = "";
            boolean theSignePositive = true;
            String theDescription = "";
            boolean isRealLine = false;
            String theDateTransaction = "";
            String theDateTransactionLast = "";
            String theDateTransactionLastFormatted = "";
            String theMontant = "";
            String theMontantLegacy = "";

            String theDecompte = "";
            String theDateTraitement = "";

            String theSolde = "";
            boolean isSoldeReady = false;

            boolean isEcritureLot = false;
            boolean isStuffBail = false;

            String theOwner = "";
            boolean immoOwnerFound = false;
            for (String line : lines)
            {
                nbLine++;

                // Debit/Credit column marker added by FileHelper.readFullPdf (layout mode)
                boolean columnKnown = false;
                boolean isCreditColumn = false;
                if (line.endsWith(" ##C"))
                {
                    columnKnown = true;
                    isCreditColumn = true;
                    line = line.substring(0, line.length() - 4);
                }
                else if (line.endsWith(" ##D"))
                {
                    columnKnown = true;
                    line = line.substring(0, line.length() - 4);
                }

                // Mapping desc
                for (Map.Entry<String, String> entry : mapping.entrySet())
                {
                    if (line.startsWith(entry.getKey()))
                    {
                        line = StringUtils.replace(line,entry.getKey(),entry.getValue());
                        break;
                    }
                }


                isRealLine = false;
                String fullLine = line;
                LOG.debug("#{} [{}]", nbLine, line);
                String theAdditionalComment = "";

                if (!immoOwnerFound)
                {
                    // 1er ligne, num d\u00e9compte + date
                    if (line.contains("SCI JEMASARAEL") && (line.contains("Relev\u00e9") || line.contains("Principal") || line.contains("SCI JEMASARAEL") && line.contains(" du ")))
                    {
                        line = StringUtils.substringAfterLast(line, "D\u00e9compte n\u00b0");
                        line = line.trim();
                        theOwner = "SCI JEMASARAEL";
                        immoOwnerFound = true;
                    }
                    else if ((line.contains("Mr & Mme GRUNNAGEL") || line.contains("Mr & Mme   GRUNNAGEL")) && line
                            .contains("Relev\u00e9"))
                    {
                        line = StringUtils.substringAfterLast(line, "n\u00b0");
                        line = line.trim();
                        theOwner = "Mr & Mme GRUNNAGEL";
                        immoOwnerFound = true;
                    }

                    if (immoOwnerFound)
                    {
                        String[] lineSplit = line.split("du ");
                        if (lineSplit.length > 1)
                        {
                            theDecompte = lineSplit[0].trim();
                            theDateTraitement = lineSplit[1];

                            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");
                            LocalDate statementDate = LocalDate.parse(theDateTraitement, formatter);

                            DateTimeFormatter formatterDate = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRANCE);
                            theDateTransactionLast = statementDate.format(formatterDate);
                            LOG.info("Owner[{}]Number[{}]-Date[{}]({})", theOwner, theDecompte, theDateTraitement,
                                    theDateTransactionLast);

                            String targetFilename = bankFile.getFile().getName();
                            if (!bankFile.getFile().getName().startsWith("2019-") && !bankFile.getFile().getName()
                                    .startsWith("2018-"))
                            {
                                final String statementYear = theDateTraitement
                                        .substring(theDateTraitement.length() - 4);
                                final String statementMonth = theDateTraitement.substring(3, 5);
                                final String statementDay = theDateTraitement.substring(0, 2);

                                targetFilename =
                                        statementYear + "-" + statementMonth + "-" + statementDay + "-#THE_BIEN#-D\u00e9compte n\u00b0" + theDecompte + ".pdf"; //+ bankFile.getFile().getName();
                            }

                            bankFile.setToMoveToArchive(true);
                            bankFile.setTargetName(getArchiveDir() + "/#THE_BIEN#/" + targetFilename);
                        }
                        else
                        {
                            // skip this line
                            LOG.info(">> skip this line [{}]", line);
                        }
                    }
                }
                else if (line.trim().equals("L"))
                {
                    // ERROR
                }
                else if (StringUtils.isEmpty(line.trim()))
                {
                    // empty line
                }
                else if (line.contains("Sous-totaux"))
                {
                    isEcritureLot = false;
                    isStuffBail = false;
                }
                else if (line.startsWith("Bail"))
                {
                    theBail = line.replace("Bail ", "");
                    isStuffBail = true;
                }
                else if (line.contains("rue Beethoven") && !line.contains("rue Beethoven, "))
                {
                    theBien = "Beethoven";
                    isStuffBail = false;
                    LOG.info("Bien[{}]", theBien);
                }
                else if (line.contains("rue Bellevue"))
                {
                    theBien = "Bellevue";
                    isStuffBail = false;
                    LOG.info("Bien[{}]", theBien);
                }
                else if (line.startsWith("Ecritures de l'immeuble"))
                {
                    if (theBien.equals("Bellevue"))
                    {
                        theBail = "Gestion Maison";
                        theTypeLot = "Maison";
                    }
                    else
                    {
                        theBail = "Gestion Immeuble";
                        theTypeLot = "Immeuble";
                    }
                    LOG.debug("typeLot[{}] fetch from line [{}]", theTypeLot, fullLine);

                    theSignePositive = false;
                    isStuffBail = false;
                }
                else if (line.contains("rue Beethoven, "))
                {
                    theTypeLot = line.replace("Lot 36 rue Beethoven, ", "");
                    theTypeLot = theTypeLot.replace("ot 36 rue Beethoven, ", "");
                    theTypeLot = theTypeLot.replace("LLocal commercial", "Local commercial");
                    theTypeLot = theTypeLot.replace("LGarage", "Garage");

                    if (theTypeLot.contains("Appartement Type 3"))
                    {
                        theTypeLot = "Appartement";
                        LOG.debug("typeLot[{}] fetch from line [{}]", theTypeLot, fullLine);
                    } else {
                        LOG.debug("typeLot[{}] fetch from line [{}]", theTypeLot, fullLine);
                    }
                    theSignePositive = true;
                    isStuffBail = false;
                }
                else if (line.contains("rue Bellevue"))
                {
                    theBail = "Gestion Maison";
                    theTypeLot = "Maison";
                    theSignePositive = true;
                    isStuffBail = false;
                }
                else if (line.startsWith("Ecritures du lot"))
                {
                    theSignePositive = false;
                    isEcritureLot = true;
                    isStuffBail = false;
                }
                else if (line.startsWith("ORPI DOENST IMMO"))
                {
                    isEcritureLot = false;
                    isStuffBail = false;
                }
                else if (!isSoldeReady && line.contains("Solde en votre faveur au "))
                {
                    theSolde = line.replace("Solde en votre faveur au ", "@");
                    theSolde = StringUtils.substringAfter(theSolde, " ");
                    LOG.info("Solde[{}] fetch from line [{}]", theSolde, fullLine);
                    isStuffBail = false;
                    isSoldeReady = true;

                    bankFile.setTargetName(bankFile.getTargetName().replace("#THE_BIEN#", theBien));

                }
                else if (!isSoldeReady && line.contains("Solde nul au "))
                {
                    theSolde = line.replace("Solde nul au ", "@");
                    theSolde = StringUtils.substringAfter(theSolde, " ");
                    LOG.info("Solde[{}] fetch from line [{}]", theSolde, fullLine);
                    isStuffBail = false;
                    isSoldeReady = true;

                    bankFile.setTargetName(bankFile.getTargetName().replace("#THE_BIEN#", theBien));
                }
                else if (line.contains("Acompte au "))
                {
                    theSolde = line.replace("Acompte au ", "@");
                    theSolde = theSolde.replace(" SCI JEMASARAEL", "");
                    theSolde = StringUtils.substringAfter(theSolde, " ");
                    LOG.info("Solde[{}] fetch from line [{}]", theSolde, fullLine);
                    isStuffBail = false;
                    isSoldeReady = true;

                    bankFile.setTargetName(bankFile.getTargetName().replace("#THE_BIEN#", theBien));
                }
                else if (line.startsWith("Loyer ") || line.startsWith("Provision charges courantes ") || line
                        .startsWith("Garantie loyers impay\u00e9s (GLI)") || line.startsWith("Honoraires de gestion ")
                        || line.startsWith("Assurance loyers impay\u00e9s") || line.startsWith("Garantie des loyers") || line
                        .startsWith("D\u00e9p\u00f4t de garantie")
                        || isStuffBail)
                {
                    theDescription = "";
                    boolean oneTimeNegativeSign = false;
                    boolean oneTimePositiveSign = false;
                    if (line.startsWith("Provision charges courantes "))
                    {
                        theOperation = "Charge";
                        line = line.replace("Provision charges courantes ", "");
                        if (line.contains(" au "))
                        {
                            int posAu = line.indexOf(" au ");
                            String subDate = line.substring(0, posAu);
                            String subDateMonth = theDateTransactionLast;
                            try
                            {
                                Date subDateParsed = new SimpleDateFormat("dd/MM/yy", Locale.FRANCE).parse(subDate);
                                subDateMonth = new SimpleDateFormat("MMMM yyyy", Locale.FRANCE).format(subDateParsed);
                            }
                            catch (ParseException e)
                            {
                                LOG.error("Cannot extract sub date [{}]", subDate);
                            }
                            line = subDateMonth + line.substring(posAu + posAu + 4);
                        }
                    }
                    else if (line.startsWith("D\u00e9p\u00f4t de garantie (conserv\u00e9)"))
                    {
                        theOperation = "D\u00e9pot de garantie";
                        line = line.replace("D\u00e9p\u00f4t de garantie (conserv\u00e9", "");
                        line = StringUtils.substringAfter(line, ") ");
                        line = theDateTransactionLast + " 5,84 " + line;
                        theAdditionalComment = " (conserv\u00e9)";
                        oneTimeNegativeSign = true;
                    }
                    else if (line.startsWith("D\u00e9p\u00f4t de garantie"))
                    {
                        theOperation = "D\u00e9pot de garantie";
                        line = line.replace("D\u00e9p\u00f4t de garantie", "");
                        line = theDateTransactionLast + " 5,84 " + line;
                        theAdditionalComment = " (vers\u00e9)";
                    }
                    else if (line.startsWith("Loyer "))
                    {
                        theOperation = "Loyer";
                        line = line.replace("Loyer ", "");
                        if (line.contains(" au "))
                        {
                            int posAu = line.indexOf(" au ");
                            String subDate = line.substring(0, posAu);
                            String subDateMonth = theDateTransactionLast;
                            try
                            {
                                Date subDateParsed = new SimpleDateFormat("dd/MM/yy", Locale.FRANCE).parse(subDate);
                                subDateMonth = new SimpleDateFormat("MMMM yyyy", Locale.FRANCE).format(subDateParsed);
                            }
                            catch (ParseException e)
                            {
                                LOG.error("Cannot extract sub date [{}]", subDate);
                            }
                            line = subDateMonth + line.substring(posAu + posAu + 4);
                        }
                    }
                    else if (line.startsWith("Garantie loyers impay\u00e9s (GLI)"))
                    {
                        theOperation = "Assurance";
                        line = line.replace("Garantie loyers impay\u00e9s (GLI) ", "");
                        line = StringUtils.substringAfter(line, ") ");
                        line = theDateTransactionLast + " 5,84 " + line;
                        theAdditionalComment = " (garantie des loyers impay\u00e9s (GLI))";
                    }
                    else if (line.startsWith("Assurance loyers impay\u00e9s"))
                    {
                        theOperation = "Assurance";
                        line = line.replace("Assurance loyers impay\u00e9s ", theDateTransactionLast + " 5,84 ");
                        theAdditionalComment = " (assurance loyer impay\u00e9s)";
                    }
                    else if (line.startsWith("Garantie des loyers"))
                    {
                        theOperation = "Assurance";
                        line = line.replace("Garantie des loyers ", theDateTransactionLast + " 5,84 ");
                        theAdditionalComment = " (garantie des loyers)";
                    }
                    else if (line.startsWith("Honoraires de gestion 5,84% "))
                    {
                        theOperation = "Frais";
                        line = theDateTransactionLast + " 5,84 " + StringUtils.substringAfterLast(line, " ");
                    }
                    else if (line.startsWith("Honoraires de gestion 7,00% "))
                    {
                        theOperation = "Frais";
                        line = theDateTransactionLast + " 5,84 " + StringUtils.substringAfterLast(line, " ");
                    }
                    else if (line.startsWith("Frais d'\u00e9tat des lieux "))
                    {
                        theOperation = "Frais";
                        line = theDateTransactionLast + " 5,84 " + StringUtils.substringAfterLast(line, " ");
                    }
                    else if (line.contains("Solde Charges courantes"))
                    {
                        theOperation = "Charge";
                        theDescription = "Solde Charges courantes";
                        oneTimeNegativeSign = true;
                    }
                    else if (line.contains("Remb. D\u00e9p\u00f4t de garantie (conserv\u00e9)"))
                    {
                        theOperation = "D\u00e9pot de garantie";
                        line = line.replace("Remb. D\u00e9p\u00f4t de garantie (conserv\u00e9)",
                                "Remb. D\u00e9p\u00f4t de garantie (conserv\u00e9) 7,00");
                        oneTimeNegativeSign = true;
                    }
                    else if (line.contains("Remb. D\u00e9p\u00f4t de garantie"))
                    {
                        line = line.replace("Remb. D\u00e9p\u00f4t de garantie", "Remb. D\u00e9p\u00f4t de garantie 7,00");
                        theOperation = "D\u00e9pot de garantie";
                    }
                    else
                    {
                        theOperation = "Loyer";
                        line = line.replace("Loyer ", "");
                    }

                    // Split on % commission/tva applied
                    if (line.contains(" 5,84"))
                    {
                        line = line.replace(" 5,84", "@");
                    }
                    else if (line.contains(" 7,00"))
                    {
                        line = line.replace(" 7,00", "@");
                    }
                    else
                    {
                        LOG.warn("line [{}] without <5,84 or 7,00> as separator. Assume last space", line);
                        line = StringUtils.substringBeforeLast(line, " ") + "@" + StringUtils.substringAfterLast(line, " ");
                        theOperation = "Travaux"; // assume weird lines are these
                    }

                    theDateTransaction = line;
                    theDateTransaction = theDateTransaction.replace(" (solde)", "");
                    theDateTransaction = theDateTransaction.replace(" (partiel)", "");
                    theDateTransaction = theDateTransaction.replace(" (reliquat)", "");
                    // theDateTransaction = theDateTransaction.toLowerCase();

                    //String[] dateSplit = theDateTransaction.split(" ");
                    String dateSplited = StringUtils.substringBeforeLast(theDateTransaction, "@");
                    String afterDateSplited = StringUtils.substringAfterLast(theDateTransaction, "@").trim();
                    if (StringUtils.isEmpty(afterDateSplited))
                    {
                        afterDateSplited = StringUtils.substringAfterLast(theDateTransaction, " ").trim();
                    }

                    //                    LOG.info("Split [{}] > [{}]//[{}]",theDateTransaction,dateSplited,afterDateSplited);

                    theDateTransactionLast = dateSplited;
                    if (StringUtils.isEmpty(dateSplited))
                    {
                        LOG.warn("No date here [{}] > [{}]", line, dateSplited);
                    }
                    try
                    {
                        String[] dateSplit = dateSplited.split(" ");

                        String mois = dateSplit[0];
                        if (mois.equals("AOUT"))
                        {
                            mois = "Ao\u00fbt";
                        }
                        else if (mois.equals("DECEMBRE"))
                        {
                            mois = "D\u00e9cembre";
                        }

                        try {
                            Date date = new SimpleDateFormat("MMMM", Locale.FRANCE).parse(mois);
                            Calendar cal = Calendar.getInstance();
                            cal.setTime(date);

                            String annee = dateSplit[1];
                            if (annee.length() == 2) {
                                annee = "20" + annee;
                            }

                            theDateTransaction = String.format("01/%02d/%s", cal.get(Calendar.MONTH) + 1, annee);
                        } catch (java.text.ParseException e) {
                            //LOG.error("Creating date[{}]>[{}]", theDateTransaction, dateSplited, e);
                            LOG.warn("Cannot cast [{}] as date : Assume date [{}] for line [{}]", mois,
                                    theDateTraitement, fullLine);
                            theDateTransaction = theDateTraitement;
                            theAdditionalComment = "(" + dateSplited + ")";
                        }


                        theDateTransactionLastFormatted = theDateTransaction;
                    }
                    catch (Exception e)
                    {
                        LOG.error("Creating date[{}]>[{}]", theDateTransaction, dateSplited, e);
                        //System.err.println("Date = " + theDateTransaction);
                    }

                    // TODO: faut virer le nom du bail dans la description
                    if (StringUtils.isEmpty(theDescription))
                    {
                        theDescription = dateSplited;
                        theDescription = theDescription.replace(" MME GASPARINI CECIL", "");
                        theDescription = theDescription.replace(" MLLE MICHELE NGATOU", "");
                        theDescription = theDescription.replace(" MME JEANNINE FRIGOL", "");
                    }


                    if (oneTimeNegativeSign)
                    {
                        theMontant = "-" + afterDateSplited;
                    }
                    else if (oneTimePositiveSign)
                    {
                        theMontant = afterDateSplited;
                    }
                    else
                    {
                        if (line.contains("(conserv\u00e9)")) {
                            theMontant = !theSignePositive ? afterDateSplited : "-" + afterDateSplited;
                        } else {
                            theMontant = theSignePositive ? afterDateSplited : "-" + afterDateSplited;
                        }
                    }

                    theMontantLegacy = theMontant;
                    if (columnKnown)
                    {
                        // sign from the PDF column: credit = +, debit = -
                        theMontant = (isCreditColumn ? "" : "-") + StringUtils.removeStart(afterDateSplited, "-");
                    }

                    isRealLine = true;
                    LOG.info("realLine.loyerOuAutre [{}] [{}]", fullLine, theMontant);
                }
                else if (isEcritureLot)
                {
                    // Ligne de travaux
                    theDescription = StringUtils.substringBeforeLast(line, " ");

                    theMontant = StringUtils.substringAfterLast(line, " ");
                    theMontant = theSignePositive ? theMontant : "-" + theMontant;
                    theMontantLegacy = theMontant;
                    if (columnKnown)
                    {
                        theMontant = (isCreditColumn ? "" : "-") + StringUtils.removeStart(StringUtils.substringAfterLast(line, " "), "-");
                    }

                    isRealLine = true;
                    LOG.info("realLine.ecritureLot [{}] [{}]", fullLine, theMontant);

                    if (theDescription.contains("CONTRAT ENTRETIEN"))
                    {
                        theOperation = "Entretien";
                    }
                    else if (theDescription.contains("Frais d'\u00e9tat des lieux"))
                    {
                        theOperation = "Frais";
                    }
                    else
                    {
                        theOperation = "Travaux";
                    }

                    theDateTransaction = theDateTransactionLastFormatted;
                }

                if (isRealLine)
                {
                    String description =
                            theBien + "/Decompte_" + theDecompte + "/" + upperCaseFirst(theDescription.toLowerCase())
                                    + "/" + theTypeLot + "/" + theOperation + theAdditionalComment;

                    Statement statement = new Statement();

                    statement.setTier(theBail);
                    statement.setDescription(description);
                    Double amount = null;
                    try
                    {
                        amount = Double.parseDouble(theMontant.replace("--", "-").replace(",", ".").replace(" ", ""));
                        //                        LOG.info("Amount s[{}] > d[{}]",theMontant,amount);
                    }
                    catch (Exception e)
                    {
                        LOG.error("Amout cast[{}] error for line [{}]", theMontant, fullLine, e);
                    }
                    statement.setAmount(amount);

                    // DD/MM/YYYY > YYYY-MM-DD
                    DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");
                    LocalDate statementDate = LocalDate.parse(theDateTraitement, formatter);

                    statement.setStatementDate(statementDate);

                    LOG.debug("add [{}] [{}][{}] [{}]", statement.getStatementDate(), statement.getTier(), statement.getDescription(), statement.getStatementDate());

                    listStatement.add(statement);
                    legacyAmounts.add(parseAmount(theMontantLegacy));
                }
            }

            double amountTotalComputed = 0.0;
            for (Statement statement : listStatement)
            {
                // sum
                if (statement.getAmount() != null)
                {
                    LOG.debug("++amount[{}] for [{}]", statement.getAmount(), statement.getDescription());
                    amountTotalComputed += statement.getAmount();
                }
                else
                {
                    LOG.error("Amount null for [{}]", statement.getDescription());
                    statement.setAmount(0.0);
                }

                // add account
                statement.setAccountID(getAccount(accountSignature, theBien));
            }

            theSolde = theSolde.replace(" ", "").replace(",", ".");
            if (StringUtils.isEmpty(theSolde))
            {
                LOG.error("No solde found ! Computed[{}] in [{}]", amountTotalComputed,bankFile.getFile());
            }
            else
            {
                theSolde = theSolde.replace(" ", "").replace(",", ".");
                Double amountTotal = Double.parseDouble(theSolde);
                if (!areEqualByThreeDecimalPlaces(amountTotal, amountTotalComputed))
                {
                    // column-based signs do not match the solde: try the legacy (section-based) signs
                    double legacyTotal = 0.0;
                    for (Double legacyAmount : legacyAmounts)
                    {
                        if (legacyAmount != null)
                        {
                            legacyTotal += legacyAmount;
                        }
                    }
                    if (areEqualByThreeDecimalPlaces(amountTotal, legacyTotal))
                    {
                        LOG.warn("Column signs total [{}] <> solde [{}], legacy signs match : use legacy signs", amountTotalComputed, amountTotal);
                        for (int i = 0; i < listStatement.size(); i++)
                        {
                            Double legacyAmount = legacyAmounts.get(i);
                            listStatement.get(i).setAmount(legacyAmount != null ? legacyAmount : 0.0);
                        }
                        amountTotalComputed = legacyTotal;
                    }
                }
                DecimalFormat df = new DecimalFormat("#.00");
                if (areEqualByThreeDecimalPlaces(amountTotal, amountTotalComputed))
                {
                    LOG.info("Final Total [{}]==[{}] is OK [{}] - [{}]", df.format(amountTotal), df.format(amountTotalComputed),
                            theOwner,bankFile.getFile());
                }
                else
                {
                    LOG.error("Final Total [{}]<>[{}] is NOT OK [{}] - [{}]", df.format(amountTotal), df.format(amountTotalComputed),
                            theOwner,bankFile.getFile());
                }
            }
        }
        return listStatement;
    }
}
