package notrepackage;

import javacard.framework.APDU;
import javacard.framework.Applet;
import javacard.framework.ISO7816;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.OwnerPIN;
import javacard.framework.Util;

public class JCityBikeCard extends Applet {

	// CLA et INS
	public static final byte CLA_MONAPPLET = (byte) 0xB0;
	public static final byte INS_EMPRUNTER_VELO = 0x00;
	public static final byte INS_RENDRE_VELO = 0x01;
	public static final byte INS_RECHARGER_COMPTE = 0x02;
	public static final byte INS_CONSULTER_SOLDE = 0x03;
	public static final byte INS_ACHETER_ABONNEMENT = 0x04;
	public static final byte INS_LEVER_SUSPENSION = 0x05;
	public static final byte INS_DEBLOQUER_CARTE = 0x06;
	public static final byte INS_CONSULTER_JOURNAL = 0x07;
	public static final byte INS_EFFACER_JOURNAL = 0x08;

	// Personnalisation
	public static final byte MAX_BALANCE = 0x7F;
	public static final byte MAX_CREDIT = 0x7F;
	public static final short MAX_NB_TRANSACTION = 0xFF;

	public static final byte TYPE_CLASSIQUE = 1;
	public static final byte TYPE_ELECTRIQUE = 2;
	public static final byte COUT_CLASSIQUE = 1;
	public static final byte COUT_ELECTRIQUE = 4;
	public static final byte COUT_ELECTRIQUE_ABONNE = 2;
	public static final short MAX_ELEC_ABONNEMENT = 5;

	public static final byte PIN_LENGTH = 4;
	public static final byte PUK_LENGTH = 8;
	public static final byte PIN_TRY_LIMIT = 3;
	public static final byte PUK_TRY_LIMIT = 3;
	private static final byte[] DEFAULT_PIN = { 1, 2, 3, 4 };
	private static final byte[] DEFAULT_PUK = { 1, 2, 3, 4, 5, 6, 7, 8 };

	// Premier jour de chaque mois
	private static final short[] DEBUT_MOIS = { 1, 32, 60, 91, 121, 152, 182, 213, 244, 274, 305, 335 };

	// Indicateurs d'état renvoyés par la consultation
	public static final byte ETAT_SUSPENDUE = 0x01;
	public static final byte ETAT_BLOQUEE = 0x02;

	// Journal
	public static final byte LOG_EMPRUNT = 1;
	public static final byte LOG_RESTITUTION = 2;
	public static final byte LOG_SUSPENSION = 3;
	public static final byte LOG_RECHARGE = 4;
	public static final byte LOG_ABONNEMENT = 5;
	public static final short LOG_TAILLE_ENTREE = 8;
	public static final short LOG_NB_ENTREES = 16;

	// Exception
	public static final short SW_CARTE_MORTE = (short) 0x9101;
	public static final short SW_CARTE_BLOQUEE = (short) 0x9102;
	public static final short SW_CARTE_SUSPENDUE = (short) 0x9103;
	public static final short SW_EMPRUNT_EN_COURS = (short) 0x9104;
	public static final short SW_AUCUN_EMPRUNT = (short) 0x9105;
	public static final short SW_SOLDE_INSUFFISANT = (short) 0x9106;
	public static final short SW_MONTANT_INVALIDE = (short) 0x9107;
	public static final short SW_SOLDE_MAX_DEPASSE = (short) 0x9108;
	public static final short SW_MAX_TRANSACTIONS = (short) 0x9109;
	public static final short SW_DATE_INVALIDE = (short) 0x910A;
	public static final short SW_TYPE_VELO_INVALIDE = (short) 0x910B;
	public static final short SW_ID_VELO_INVALIDE = (short) 0x910C;
	public static final short SW_DEJA_ABONNE = (short) 0x910D;
	public static final short SW_NON_SUSPENDUE = (short) 0x910E;
	public static final short SW_NON_BLOQUEE = (short) 0x910F;
	public static final short SW_PIN_FAUX = (short) 0x63C0;
	public static final short SW_PUK_FAUX = (short) 0x63D0;

	// Attributs
	private byte balance;
	private short nbElec;
	private final OwnerPIN pin;
	private final OwnerPIN puk;
	private boolean suspendue;
	private short nbTransactions;
	private short idBike;
	private short typeBike;
	private short year;
	private short day;
	private short hour;
	private short aboYear;
	private short aboDay;

	/* Journal circulaire */
	private final byte[] journal;
	private short logSuivant; // index de la prochaine entrée à écrire
	private short logNombre;  // nombre d'entrées valides

	private JCityBikeCard() {
		pin = new OwnerPIN(PIN_TRY_LIMIT, PIN_LENGTH);
		pin.update(DEFAULT_PIN, (short) 0, PIN_LENGTH);
		puk = new OwnerPIN(PUK_TRY_LIMIT, PUK_LENGTH);
		puk.update(DEFAULT_PUK, (short) 0, PUK_LENGTH);
		journal = new byte[(short) (LOG_NB_ENTREES * LOG_TAILLE_ENTREE)];
	}

	public static void install(byte[] bArray, short bOffset, byte bLength) throws ISOException {
		new JCityBikeCard().register();
	}

	public void process(APDU apdu) throws ISOException {
		if (selectingApplet()) return;

		byte[] buffer = apdu.getBuffer();
		if (buffer[ISO7816.OFFSET_CLA] != CLA_MONAPPLET) {
			ISOException.throwIt(ISO7816.SW_CLA_NOT_SUPPORTED);
		}
		if (puk.getTriesRemaining() == 0) {
			ISOException.throwIt(SW_CARTE_MORTE);
		}

		switch (buffer[ISO7816.OFFSET_INS]) {
			case INS_EMPRUNTER_VELO:
				emprunter(apdu);
				break;
			case INS_RENDRE_VELO:
				rendre(apdu);
				break;
			case INS_RECHARGER_COMPTE:
				recharger(apdu);
				break;
			case INS_CONSULTER_SOLDE:
				consulter(apdu);
				break;
			case INS_ACHETER_ABONNEMENT:
				acheterAbonnement(apdu);
				break;
			case INS_LEVER_SUSPENSION:
				leverSuspension(apdu);
				break;
			case INS_DEBLOQUER_CARTE:
				debloquer(apdu);
				break;
			case INS_CONSULTER_JOURNAL:
				consulterJournal(apdu);
				break;
			case INS_EFFACER_JOURNAL:
				effacerJournal(apdu);
				break;
			default:
				ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
		}
	}

	private void emprunter(APDU apdu) {
		byte[] buffer = recevoir(apdu, (short) 9);
		short off = ISO7816.OFFSET_CDATA;
		short annee = buffer[off];
		short jour = Util.getShort(buffer, (short) (off + 1));
		short heure = Util.getShort(buffer, (short) (off + 3));
		short type = Util.getShort(buffer, (short) (off + 5));
		short id = Util.getShort(buffer, (short) (off + 7));
		if (suspendue) {
			ISOException.throwIt(SW_CARTE_SUSPENDUE);
		}
		if (pin.getTriesRemaining() == 0) {
			ISOException.throwIt(SW_CARTE_BLOQUEE);
		}
		if (idBike != 0) {
			ISOException.throwIt(SW_EMPRUNT_EN_COURS);
		}
		verifierDate(annee, jour);
		verifierHeure(heure);
		if (type != TYPE_CLASSIQUE && type != TYPE_ELECTRIQUE) {
			ISOException.throwIt(SW_TYPE_VELO_INVALIDE);
		}
		if (id == 0) {
			ISOException.throwIt(SW_ID_VELO_INVALIDE);
		}
		boolean abonne = abonnementValide(annee, jour);
		byte cout = 0;
		if (type == TYPE_CLASSIQUE) {
			if (!abonne) cout = COUT_CLASSIQUE;
		} else {
			if (!abonne) cout = COUT_ELECTRIQUE;
			else if (nbElec >= MAX_ELEC_ABONNEMENT) cout = COUT_ELECTRIQUE_ABONNE;
		}
		if (balance < cout) {
			ISOException.throwIt(SW_SOLDE_INSUFFISANT);
		}
		JCSystem.beginTransaction();
		balance = (byte) (balance - cout);
		if (abonne && type == TYPE_ELECTRIQUE) nbElec++;
		idBike = id;
		typeBike = type;
		year = annee;
		day = jour;
		hour = heure;
		journaliser(LOG_EMPRUNT, annee, jour, heure, id);
		JCSystem.commitTransaction();
		buffer[0] = cout;
		buffer[1] = (byte) (abonne ? 1 : 0);
		buffer[2] = balance;
		apdu.setOutgoingAndSend((short) 0, (short) 3);
	}

	private void rendre(APDU apdu) {
		byte[] buffer = recevoir(apdu, (short) 5);
		short off = ISO7816.OFFSET_CDATA;
		short annee = buffer[off];
		short jour = Util.getShort(buffer, (short) (off + 1));
		short heure = Util.getShort(buffer, (short) (off + 3));
		if (idBike == 0) {
			ISOException.throwIt(SW_AUCUN_EMPRUNT);
		}
		verifierDate(annee, jour);
		verifierHeure(heure);
		boolean memeJour = (annee == year && jour == day);
		boolean plusTard = (annee > year) || (annee == year && jour > day);
		if (!plusTard && !(memeJour && heure >= hour)) {
			ISOException.throwIt(SW_DATE_INVALIDE);
		}
		
		Util.setShort(buffer, (short) 0, idBike);
		buffer[2] = (byte) year;
		Util.setShort(buffer, (short) 3, day);
		Util.setShort(buffer, (short) 5, hour);
		buffer[7] = (byte) (plusTard ? 1 : 0);
		JCSystem.beginTransaction();
		journaliser(LOG_RESTITUTION, annee, jour, heure, idBike);
		if (plusTard) {
			suspendue = true;
			journaliser(LOG_SUSPENSION, annee, jour, heure, idBike);
		}
		idBike = 0;
		typeBike = 0;
		JCSystem.commitTransaction();
		apdu.setOutgoingAndSend((short) 0, (short) 8);
	}

	private void recharger(APDU apdu) {
		byte[] buffer = recevoir(apdu, (short) (PIN_LENGTH + 6));
		short off = (short) (ISO7816.OFFSET_CDATA + PIN_LENGTH);
		byte montant = buffer[off];
		short annee = buffer[(short) (off + 1)];
		short jour = Util.getShort(buffer, (short) (off + 2));
		short heure = Util.getShort(buffer, (short) (off + 4));
		verifierPIN(buffer);
		verifierNbTransactions();
		verifierDate(annee, jour);
		verifierHeure(heure);
		if (montant < 0 || montant > MAX_CREDIT) {
			ISOException.throwIt(SW_MONTANT_INVALIDE);
		}
		if (montant > (short) (MAX_BALANCE - balance)) {
			ISOException.throwIt(SW_SOLDE_MAX_DEPASSE);
		}

		JCSystem.beginTransaction();
		balance = (byte) (balance + montant);
		nbTransactions++;
		journaliser(LOG_RECHARGE, annee, jour, heure, montant);
		JCSystem.commitTransaction();
		buffer[0] = balance;
		apdu.setOutgoingAndSend((short) 0, (short) 1);
	}
	
	private void acheterAbonnement(APDU apdu) {
		byte[] buffer = recevoir(apdu, (short) (PIN_LENGTH + 5));
		short off = (short) (ISO7816.OFFSET_CDATA + PIN_LENGTH);
		short annee = buffer[off];
		short jour = Util.getShort(buffer, (short) (off + 1));
		short heure = Util.getShort(buffer, (short) (off + 3));
		verifierPIN(buffer);
		verifierNbTransactions();
		verifierDate(annee, jour);
		verifierHeure(heure);
		if (abonnementValide(annee, jour)) {
			ISOException.throwIt(SW_DEJA_ABONNE);
		}

		JCSystem.beginTransaction();
		aboYear = annee;
		aboDay = jour;
		nbElec = 0;
		nbTransactions++;
		journaliser(LOG_ABONNEMENT, annee, jour, heure, (short) 0);
		JCSystem.commitTransaction();
	}

	private void consulter(APDU apdu) {
		byte[] buffer = recevoir(apdu, (short) 3);
		short off = ISO7816.OFFSET_CDATA;
		short annee = buffer[off];
		short jour = Util.getShort(buffer, (short) (off + 1));
		verifierDate(annee, jour);
		boolean abonne = abonnementValide(annee, jour);
		byte etat = 0;
		if (suspendue) {
			etat = ETAT_SUSPENDUE;
		}
		if (pin.getTriesRemaining() == 0) {
			etat = ETAT_BLOQUEE;
		}

		buffer[0] = balance;
		buffer[1] = (byte) (abonne ? 1 : 0);
		buffer[2] = etat;
		Util.setShort(buffer, (short) 3, abonne ? nbElec : (short) 0);
		apdu.setOutgoingAndSend((short) 0, (short) 5);
	}

	private void leverSuspension(APDU apdu) {
		byte[] buffer = recevoir(apdu, PUK_LENGTH);
		if (!suspendue) ISOException.throwIt(SW_NON_SUSPENDUE);
		verifierPUK(buffer);
		suspendue = false;
	}

	private void debloquer(APDU apdu) {
		byte[] buffer = recevoir(apdu, PUK_LENGTH);
		if (!(pin.getTriesRemaining() == 0) && nbTransactions < MAX_NB_TRANSACTION) {
			ISOException.throwIt(SW_NON_BLOQUEE);
		}
		verifierPUK(buffer);
		JCSystem.beginTransaction();
		pin.resetAndUnblock();
		nbTransactions = 0;
		JCSystem.commitTransaction();
	}

	private void consulterJournal(APDU apdu) {
		byte[] buffer = recevoir(apdu, PUK_LENGTH);
		verifierPUK(buffer);
		short debut = (logNombre < LOG_NB_ENTREES) ? (short) 0 : logSuivant;
		short offDebut = (short) (debut * LOG_TAILLE_ENTREE);
		short total = (short) (logNombre * LOG_TAILLE_ENTREE);
		short premierBloc = (short) (total - offDebut);
		apdu.setOutgoing();
		apdu.setOutgoingLength(total);
		if (premierBloc > 0) {
			apdu.sendBytesLong(journal, offDebut, premierBloc);
		}
		if (offDebut > 0) {
			apdu.sendBytesLong(journal, (short) 0, offDebut);
		}
	}

	private void effacerJournal(APDU apdu) {
		byte[] buffer = recevoir(apdu, PUK_LENGTH);
		verifierPUK(buffer);
		JCSystem.beginTransaction();
		logSuivant = 0;
		logNombre = 0;
		JCSystem.commitTransaction();
	}
	
	
	
	

	// Méthodes utilitaires

	private byte[] recevoir(APDU apdu, short longueurAttendue) {
		byte[] buffer = apdu.getBuffer();
		short lu = apdu.setIncomingAndReceive();
		if (lu != longueurAttendue) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
		return buffer;
	}

	private void verifierPIN(byte[] buffer) {
		if (pin.getTriesRemaining() == 0) {
			ISOException.throwIt(SW_CARTE_BLOQUEE);
		}
		if (!pin.check(buffer, ISO7816.OFFSET_CDATA, PIN_LENGTH)) {
			if (pin.getTriesRemaining() == 0) ISOException.throwIt(SW_CARTE_BLOQUEE);
			ISOException.throwIt((short) (SW_PIN_FAUX | pin.getTriesRemaining()));
		}
	}

	private void verifierPUK(byte[] buffer) {
		if (!puk.check(buffer, ISO7816.OFFSET_CDATA, PUK_LENGTH)) {
			if (puk.getTriesRemaining() == 0) {
				ISOException.throwIt(SW_CARTE_MORTE);
			}
			ISOException.throwIt((short) (SW_PUK_FAUX | puk.getTriesRemaining()));
		}
	}

	private void verifierNbTransactions() {
		if (nbTransactions >= MAX_NB_TRANSACTION) ISOException.throwIt(SW_MAX_TRANSACTIONS);
	}

	private void verifierDate(short annee, short jour) {
		if (annee < 0 || annee > 99 || jour < 1 || jour > 365) {
			ISOException.throwIt(SW_DATE_INVALIDE);
		}
	}

	private void verifierHeure(short heure) {
		if (heure < 0 || heure > 1439) {
			ISOException.throwIt(SW_DATE_INVALIDE);
		}
	}

	private short mois(short jour) {
		short m = 11;
		while (jour < DEBUT_MOIS[m]) m--;
		return m;
	}

	private boolean abonnementValide(short annee, short jour) {
		return aboDay != 0 && aboYear == annee && mois(aboDay) == mois(jour);
	}

	private void journaliser(byte type, short annee, short jour, short heure, short valeur) {
		short off = (short) (logSuivant * LOG_TAILLE_ENTREE);
		journal[off] = type;
		journal[(short) (off + 1)] = (byte) annee;
		Util.setShort(journal, (short) (off + 2), jour);
		Util.setShort(journal, (short) (off + 4), heure);
		Util.setShort(journal, (short) (off + 6), valeur);
		logSuivant = (short) ((short) (logSuivant + 1) % LOG_NB_ENTREES);
		if (logNombre < LOG_NB_ENTREES) {
			logNombre++;
		}
	}
}