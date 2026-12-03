package ru.andre.tgproxy;
final class PublicDomains {
 static final String[] VALUES={"pclead.co.uk","offshor.co.uk","cakeisalie.co.uk","noskomnadzor.co.uk","lovetrue.co.uk","sorokdva.co.uk","pyatdesyatdva.co.uk","kartoshka.co.uk","sorokodin.co.uk","pyatdesyatodin.co.uk","notelega.co.uk","ebally.co.uk","nebally.co.uk","havegreatday.co.uk","pomogite.co.uk","fixtelega.co.uk","sadnews.co.uk","onedaychamp.co.uk","stopblocking.co.uk","nothingthere.co.uk"};
 private static volatile String[] current=VALUES;
 static String[] snapshot(){return current.clone();}
 static void replace(String[] values){current=values.clone();}
}
