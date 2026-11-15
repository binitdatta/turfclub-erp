"""Name pools - all invented. Picks are made through the generator's seeded Random, so runs repeat exactly."""

FIRST = """Aaron Abigail Adele Aiden Alana Alec Alice Amelia Andre Angela Annika Arlo Ava Beatrice Ben Bianca Blake Brendan
Brooke Caleb Camila Carmen Carter Cassidy Celeste Chloe Colin Connor Dalia Damian Daniel Delia Diego Dominic Eamon Edith
Eleanor Elias Elise Emmett Erin Esme Ethan Fatima Felix Fern Finn Fiona Flynn Gabriel Gemma Gideon Greta Harlan Harper
Hazel Henry Hugo Ian Imogen Ines Iris Isaac Ivy Jack Jade Jasper Joanna Jonah Josie Julian June Kai Kara Keira Kieran
Laila Lena Leo Leona Levi Liam Lila Lorenzo Lucia Luke Mabel Maeve Malik Margo Mason Matteo Maya Miles Mira Nadia Nathan
Nell Nico Nina Noah Nora Olive Omar Oscar Paige Paolo Pearl Quinn Rafael Rena Rhea Riley Rosa Rowan Ruby Sasha Seth
Sienna Silas Sloane Talia Theo Tessa Toby Uma Vera Victor Violet Wade Willa Wyatt Xavier Yara Zane Zoe""".split()

LAST = """Abbott Aguilar Ashford Bancroft Barrett Beaumont Bishop Blackwood Brennan Calloway Carver Castell Chandler Corrigan
Cortez Crane Dalton Delacroix Donnelly Draper Ellison Everly Farrow Fenwick Finch Fitzgerald Fleming Galloway Garrity
Hadley Halloran Hargrove Hawthorne Holloway Iverson Jarrett Keane Kellerman Kincaid Lacroix Langford Larkin Lindgren
Lowry Maddox Mallory McAllister McBride Mercer Moreau Navarro Nolan Okonkwo Oyelaran Pembroke Petrov Quigley Ramsey
Reyes Rhodes Riordan Rousseau Salazar Sandoval Shepherd Sinclair Sorensen Stanton Sullivan Talbot Thornton Torres
Underwood Valdez Vance Varga Wakefield Whitaker Whitlock Winslow Yamada Yardley Zamora Zielinski""".split()

ORG_STEM = """Oakridge Silverbirch Windmere Kestrel Ironbridge Meadowlark Ravensfield Stonegate Copperleaf Larkspur Fairhaven
Thistledown Blackthorn Wildrose Highcliff Ashgrove Brightwater Cedar Hollow Foxglove Juniper Lakeview Northfield Redbrook
Sandpiper Summerhill Tamarack Westbury Willowmere""".split()
ORG_FORM = ["Bloodstock LLC", "Racing Partners", "Thoroughbreds Inc", "Stud Farm LLC", "Racing Syndicate", "Equine Holdings"]

H_A = """Admiral Amber Ancient Arctic Autumn Bold Brave Bright Cajun Captain Celtic Copper Crimson Crystal Dancing Daring
Desert Distant Dusky Eastern Electric Emerald Endless Fearless Fiery Flying Frosty Gallant Gentle Gilded Golden Grand
Hidden Highland Hollow Icy Iron Jolly Lone Lucky Magic Majestic Midnight Misty Noble Northern Ocean Painted Prairie
Proud Quiet Rapid Rebel Restless River Royal Rusty Saffron Scarlet Secret Shadow Silent Silver Smoky Southern Spirited
Starlit Steady Stormy Summer Swift Thunder Timber Twilight Velvet Wild Winter Wise""".split()
H_B = """Arrow Ballad Banner Baron Bandit Blaze Breeze Bugle Cadence Canyon Charm Comet Crown Dancer Dawn Dream Echo Ember
Empire Falcon Fable Flame Flight Fortune Gale Glory Harbor Harmony Hawk Heart Hero Horizon Jester Journey Knight Lantern
Legend Maverick Melody Meteor Mirage Monarch Nomad Outlaw Phoenix Pilgrim Pirate Prince Promise Quest Radiance Ranger
Rhapsody Rider Ripple Rocket Rogue Rumor Saga Sentinel Sonnet Spark Spirit Storm Sultan Summit Tempest Thunderbolt Tide
Topaz Trail Treasure Tribute Valor Venture Voyage Warrior Whisper Wish Zephyr""".split()

RACE_SPONSORS = ["Prairie Feed", "Lakeshore", "Midwest Restaurant Supply", "Lakeside Commercial Bank", "Rollingstone",
                 "Great Lakes", "Windy City", "Paddock Grill", "Winners Bar", "Joliet Training Centre", "Heartland",
                 "Illinois Breeders", "Grandstand", "Members'"]
RACE_KINDS = ["Maiden Plate", "Maiden Special Weight", "Allowance", "Claiming Stakes", "Handicap", "Sprint", "Mile",
              "Optional Claiming", "Starter Allowance", "Classic Trial", "Juvenile Stakes", "Fillies' Stakes", "Turf Cup"]
FEATURES = ["Rollingstone Derby", "Lakeshore Oaks", "Windy City Cup", "Prairie Gold Cup", "Midwest Mile",
            "Autumn Classic", "Spring Championship", "Founders' Stakes", "Governor's Handicap", "Members' Gold Cup",
            "Joliet Juvenile", "Heartland Sprint"]


class NamePool:
    def __init__(self, rnd):
        self.rnd = rnd
        self.used_people = set()
        self.used_horses = set()
        self.used_orgs = set()

    def person(self):
        for _ in range(10000):
            n = "%s %s" % (self.rnd.choice(FIRST), self.rnd.choice(LAST))
            if n not in self.used_people:
                self.used_people.add(n)
                return n
        raise RuntimeError("person names exhausted")

    def org(self):
        for _ in range(10000):
            n = "%s %s" % (self.rnd.choice(ORG_STEM), self.rnd.choice(ORG_FORM))
            stem = n.split()[0]
            if stem not in self.used_orgs:
                self.used_orgs.add(stem)
                return n
        raise RuntimeError("organisation names exhausted")

    def horse(self):
        for _ in range(100000):
            n = "%s %s" % (self.rnd.choice(H_A), self.rnd.choice(H_B))
            if n not in self.used_horses:
                self.used_horses.add(n)
                return n
        raise RuntimeError("horse names exhausted")


def slug(name):
    return "".join(c for c in name.lower().replace(" ", ".") if c.isalnum() or c == ".").strip(".")
